package cn.qsd.tv;

import android.util.Log;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Small LAN-only HTTP and UDP endpoint. No browser or remote media URLs. */
final class TvServer implements AutoCloseable {
    private final TvProtocol protocol;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(4, 8, 15, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(16));
    private ServerSocket tcp;
    private DatagramSocket udp;
    private volatile boolean running;
    TvServer(TvProtocol protocol) { this.protocol = protocol; }

    void start() throws IOException {
        tcp = new ServerSocket();
        try {
            tcp.setReuseAddress(true);
            tcp.bind(new InetSocketAddress("0.0.0.0", TvProtocol.PORT));
            udp = new DatagramSocket(null);
            udp.bind(new InetSocketAddress("0.0.0.0", TvProtocol.PORT));
            running = true;
            Thread accept = new Thread(this::accept, "QSD-TV-HTTP");
            Thread discover = new Thread(this::discover, "QSD-TV-UDP");
            accept.setDaemon(true); discover.setDaemon(true);
            accept.start(); discover.start();
            Log.i("QSD-TV", "LAN_LISTENING port=" + TvProtocol.PORT);
        } catch (IOException failure) { close(); throw failure; }
    }

    boolean running() { return running; }

    private static boolean local(InetAddress address) {
        if (!(address instanceof Inet4Address)) return false;
        byte[] ip = address.getAddress();
        int a = ip[0] & 255, b = ip[1] & 255;
        return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b >= 16 && b <= 31);
    }

    private void accept() {
        while (running) {
            try {
                Socket client = tcp.accept();
                if (!local(client.getInetAddress())) { client.close(); continue; }
                try { workers.execute(() -> serve(client)); }
                catch (RejectedExecutionException busy) { client.close(); }
            } catch (IOException stopped) { if (running) Log.w("QSD-TV", "HTTP_ACCEPT_FAILED"); }
        }
    }

    private void discover() {
        while (running) {
            try {
                DatagramPacket packet = new DatagramPacket(new byte[128], 128);
                udp.receive(packet);
                if (!local(packet.getAddress())) continue;
                String answer = protocol.discovery(new String(packet.getData(), 0, packet.getLength(), StandardCharsets.US_ASCII));
                if (answer != null) {
                    byte[] data = answer.getBytes(StandardCharsets.US_ASCII);
                    udp.send(new DatagramPacket(data, data.length, packet.getAddress(), packet.getPort()));
                    Log.i("QSD-TV", "DISCOVERY_REPLY");
                }
            } catch (IOException stopped) { if (running) Log.w("QSD-TV", "UDP_RECEIVE_FAILED"); }
        }
    }

    private static String line(InputStream input, int maximum) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = 0; i <= maximum; i++) {
            int value = input.read();
            if (value == -1) throw new EOFException();
            if (value == '\n') {
                byte[] data = bytes.toByteArray();
                if (data.length == 0 || data[data.length - 1] != '\r') throw new IOException("Invalid HTTP line");
                return new String(data, 0, data.length - 1, StandardCharsets.ISO_8859_1);
            }
            bytes.write(value);
        }
        throw new IOException("HTTP header too long");
    }

    private void serve(Socket client) {
        try (Socket socket = client) {
            socket.setSoTimeout(4000);
            BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
            OutputStream output = socket.getOutputStream();
            String[] request = line(input, 2048).split(" ", -1);
            if (request.length != 3 || !request[0].equals("POST") || !request[2].matches("HTTP/1\\.[01]")) {
                reply(output, new TvProtocol.Response(403, "{}")); return;
            }
            String route = request[1];
            Map<String, String> headers = new LinkedHashMap<>();
            int total = 0;
            while (true) {
                String header = line(input, 4096);
                if (header.isEmpty()) break;
                total += header.length();
                if (total > 16384 || headers.size() >= 64) throw new IOException("Too many HTTP headers");
                int at = header.indexOf(':');
                if (at < 1) throw new IOException("Invalid HTTP header");
                String name = header.substring(0, at).toLowerCase(Locale.ROOT);
                if (headers.put(name, header.substring(at + 1).trim()) != null) throw new IOException("Repeated HTTP header");
            }
            String length = headers.getOrDefault("content-length", "");
            if (!length.matches("[0-9]{1,8}") || headers.containsKey("transfer-encoding")) {
                reply(output, new TvProtocol.Response(400, "{}")); return;
            }
            int count = Integer.parseInt(length);
            if (count < 1 || count > (route.equals("/event") ? TvProtocol.MAX_PACKET : 256)) {
                reply(output, new TvProtocol.Response(400, "{}")); return;
            }
            byte[] body = new byte[count];
            int read = 0;
            while (read < count) {
                int received = input.read(body, read, count - read);
                if (received == -1) throw new EOFException();
                read += received;
            }
            TvProtocol.Response response = protocol.request(route, headers, body, socket.getInetAddress().getHostAddress());
            reply(output, response);

        } catch (IOException ignored) { }
    }

    private static void reply(OutputStream out, TvProtocol.Response response) throws IOException {
        byte[] body = response.body.getBytes(StandardCharsets.UTF_8);
        String header = "HTTP/1.1 " + response.code + (response.code == 200 ? " OK" : " Error") +
            "\r\nContent-Type: application/json; charset=utf-8\r\nCache-Control: no-store\r\nConnection: close\r\nContent-Length: " + body.length + "\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.US_ASCII)); out.write(body); out.flush();
    }

    @Override public void close() {
        running = false;
        if (udp != null) udp.close();
        if (tcp != null) try { tcp.close(); } catch (IOException ignored) { }
        workers.shutdownNow();
    }
}
