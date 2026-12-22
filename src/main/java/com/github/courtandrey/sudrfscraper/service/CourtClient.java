package com.github.courtandrey.sudrfscraper.service;

import org.apache.http.HttpResponse;
import org.apache.http.NoHttpResponseException;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.util.EntityUtils;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketException;

/**
 * The only way to read a court page over plain HTTP: keeps the common rate and waits out refusals.
 * <p>
 * A refusal (429 or a reset connection) concerns our address, not the court, so the same page is
 * asked for again after the pause instead of marking the court as broken. A reset may also come
 * from one dead court, which is why the attempts are limited.
 */
public class CourtClient {
    static final int ATTEMPTS = 5;
    private static final int TOO_MANY_REQUESTS = 429;

    private final RequestPacer pacer;

    public CourtClient(RequestPacer pacer) {
        this.pacer = pacer;
    }

    public static CourtClient getInstance() {
        return new CourtClient(RequestPacer.getInstance());
    }

    public String getPage(HttpGet get, int timeoutMs) throws IOException {
        String reason = null;
        for (int i = 0; i < ATTEMPTS; i++) {
            long startedAt = waitForTurn();
            get.reset();
            try (CloseableHttpClient httpClient = HttpClients.custom().disableAutomaticRetries()
                    .setDefaultRequestConfig(RequestConfig.custom()
                            .setConnectTimeout(timeoutMs)
                            .setConnectionRequestTimeout(timeoutMs)
                            .setSocketTimeout(timeoutMs).build()).build()) {
                HttpResponse response = httpClient.execute(get);
                int status = response.getStatusLine().getStatusCode();
                if (status != TOO_MANY_REQUESTS) {
                    String page = EntityUtils.toString(response.getEntity());
                    pacer.accepted(startedAt);
                    return page;
                }
                reason = "HTTP 429";
            } catch (SocketException | NoHttpResponseException e) {
                if (!isReset(e)) throw e;
                reason = "connection reset";
            }
            pacer.refused(startedAt, reason + ", " + get.getURI().getHost());
        }
        throw new ServerRefusesException(reason + " " + ATTEMPTS + " times in a row: " + get.getURI());
    }

    private static boolean isReset(IOException e) {
        return e instanceof NoHttpResponseException
                || (e.getMessage() != null && e.getMessage().toLowerCase().contains("reset"));
    }

    private long waitForTurn() throws InterruptedIOException {
        try {
            return pacer.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while waiting for the request's turn");
        }
    }

    /** Not a SocketException on purpose: callers retry those at once, and we have waited already. */
    public static class ServerRefusesException extends IOException {
        public ServerRefusesException(String message) {
            super(message);
        }
    }
}
