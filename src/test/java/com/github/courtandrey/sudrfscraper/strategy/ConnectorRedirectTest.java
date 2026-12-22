package com.github.courtandrey.sudrfscraper.strategy;

import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.CourtConfiguration;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.Level;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Courts moved from "court--region.sudrf.ru" to "court.region.sudrf.ru" and the old address
 * redirects to the new one. The new server redirects any request that names another host, so a
 * client that keeps sending the old name goes round in circles. Offline: one local server plays
 * both hosts, "localhost" as the old name and "127.0.0.1" as the new one.
 */
class ConnectorRedirectTest {
    private HttpServer server;
    private int port;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        port = server.getAddress().getPort();
        String newHost = "127.0.0.1:" + port;
        server.createContext("/", exchange -> {
            if (newHost.equals(exchange.getRequestHeaders().getFirst("Host"))) {
                byte[] body = "<html><body>found</body></html>".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } else {
                exchange.getResponseHeaders().set("Location", "http://" + newHost + exchange.getRequestURI());
                exchange.sendResponseHeaders(301, -1);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void followsCourtToItsNewAddress() throws Exception {
        String oldAddress = "http://localhost:" + port;
        CourtConfiguration cc = new CourtConfiguration();
        cc.setLevel(Level.DISTRICT);
        cc.setSearchString(oldAddress);
        cc.setConnection(Connection.REQUEST);

        assertEquals("found", new Connector(cc).getDocument(oldAddress + "/modules.php").text());
    }
}
