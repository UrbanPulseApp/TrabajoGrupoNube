package com.urbanpulse.context.external.opendata;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

class StubOpenDataServer {

    static final String LAST_MODIFIED = "Sat, 26 Dec 2026 04:10:07 GMT";

    private final HttpServer server;
    private final Map<String, Reply> replies = new ConcurrentHashMap<>();
    private final AtomicInteger requests = new AtomicInteger();

    StubOpenDataServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
        server.setExecutor(Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", this::handle);
        server.start();
    }

    String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    void serve(String path, String body, String etag) {
        replies.put(path, new Reply(200, body, etag, null, 0));
        requests.set(0);
    }

    void fail(String path, int status, String retryAfter) {
        replies.put(path, new Reply(status, "error", null, retryAfter, 0));
        requests.set(0);
    }

    void delay(String path, long millis) {
        replies.put(path, new Reply(200, "late", null, null, millis));
        requests.set(0);
    }

    int getRequests() {
        return requests.get();
    }

    private void handle(HttpExchange exchange) throws IOException {
        requests.incrementAndGet();
        Reply reply = replies.get(exchange.getRequestURI().getPath());
        try {
            if (reply.delay > 0) {
                Thread.sleep(reply.delay);
            }
            if (reply.retryAfter != null) {
                exchange.getResponseHeaders().add("Retry-After", reply.retryAfter);
            }
            if (reply.etag != null) {
                exchange.getResponseHeaders().add("ETag", reply.etag);
                exchange.getResponseHeaders().add("Last-Modified", LAST_MODIFIED);
                if (reply.etag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
                    exchange.sendResponseHeaders(304, -1);
                    return;
                }
            }
            byte[] body = reply.body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status, body.length);
            exchange.getResponseBody().write(body);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            exchange.close();
        }
    }

    private static final class Reply {

        private final int status;
        private final String body;
        private final String etag;
        private final String retryAfter;
        private final long delay;

        private Reply(int status, String body, String etag, String retryAfter, long delay) {
            this.status = status;
            this.body = body;
            this.etag = etag;
            this.retryAfter = retryAfter;
            this.delay = delay;
        }
    }
}
