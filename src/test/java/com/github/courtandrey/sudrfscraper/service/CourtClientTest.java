package com.github.courtandrey.sudrfscraper.service;

import com.sun.net.httpserver.HttpServer;
import org.apache.http.client.methods.HttpGet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/** Offline: a local server plays the courts and refuses the first {@code refusals} requests. */
class CourtClientTest {
    private final List<Long> arrivals = Collections.synchronizedList(new ArrayList<>());
    private volatile int refusals = 0;
    private HttpServer server;
    private ExecutorService serverThreads;
    private String url;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        serverThreads = Executors.newCachedThreadPool();
        server.setExecutor(serverThreads);
        server.createContext("/", exchange -> {
            int n;
            synchronized (arrivals) {
                arrivals.add(System.nanoTime() / 1_000_000);
                n = arrivals.size();
            }
            byte[] body = "page".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(n <= refusals ? 429 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        serverThreads.shutdownNow();
    }

    @Test
    void threadsShareOneRate() throws Exception {
        CourtClient client = new CourtClient(new RequestPacer(100, 1000));
        ExecutorService threads = Executors.newFixedThreadPool(4);
        List<Future<String>> pages = new ArrayList<>();
        for (int i = 0; i < 6; i++) pages.add(threads.submit(() -> client.getPage(new HttpGet(url), 5000)));
        for (Future<String> page : pages) assertEquals("page", page.get());
        threads.shutdown();
        long took = arrivals.get(5) - arrivals.get(0);
        assertTrue(took >= 400, "6 requests at 100 ms apart arrived within " + took + " ms");
    }

    @Test
    void waitsOutRefusalAndReturnsThePage() throws Exception {
        refusals = 2;
        assertEquals("page", new CourtClient(new RequestPacer(0, 150)).getPage(new HttpGet(url), 5000));
        assertEquals(3, arrivals.size());
        assertTrue(arrivals.get(1) - arrivals.get(0) >= 140, "first pause");
        assertTrue(arrivals.get(2) - arrivals.get(1) >= 280, "second pause is twice as long");
    }

    @Test
    void refusalStopsOtherRequestsToo() throws Exception {
        RequestPacer pacer = new RequestPacer(0, 300);
        long started = pacer.acquire();
        pacer.refused(started, "test");
        pacer.refused(started, "same refusal seen by a parallel request");
        long next = pacer.acquire();
        assertTrue(next - started >= 290 && next - started < 550, "one pause, not two: " + (next - started));
    }

    @Test
    void givesUpAfterLimitedAttempts() {
        refusals = 100;
        assertThrows(CourtClient.ServerRefusesException.class,
                () -> new CourtClient(new RequestPacer(0, 1)).getPage(new HttpGet(url), 5000));
        assertEquals(CourtClient.ATTEMPTS, arrivals.size());
    }

    @Test
    void resetConnectionCountsAsRefusal() throws Exception {
        try (ServerSocket resetting = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))) {
            int[] connections = {0};
            Thread acceptor = new Thread(() -> {
                try {
                    while (true) {
                        Socket socket = resetting.accept();
                        connections[0]++;
                        socket.getInputStream().read();
                        socket.setSoLinger(true, 0); // close with RST
                        socket.close();
                    }
                } catch (Exception ignored) {
                    // the test closed the socket
                }
            });
            acceptor.setDaemon(true);
            acceptor.start();
            String address = "http://127.0.0.1:" + resetting.getLocalPort() + "/";
            assertThrows(CourtClient.ServerRefusesException.class,
                    () -> new CourtClient(new RequestPacer(0, 1)).getPage(new HttpGet(address), 5000));
            assertEquals(CourtClient.ATTEMPTS, connections[0]);
        }
    }
}
