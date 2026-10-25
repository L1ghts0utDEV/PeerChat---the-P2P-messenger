package peerchat.net;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

/** Sends one request to another device and returns its reply. Always uses timeouts. */
public final class PeerClient {
    private PeerClient() {}

    public static Frame request(String host, int port, Frame request) throws IOException {
        return request(host, port, request, Protocol.CONNECT_TIMEOUT_MS, Protocol.READ_TIMEOUT_MS);
    }

    public static Frame request(String host, int port, Frame request, int connectTimeoutMs, int readTimeoutMs)
            throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            socket.setSoTimeout(readTimeoutMs);
            socket.setTcpNoDelay(true);
            Wire.writeLine(socket.getOutputStream(), request.format());
            String line = Wire.readLine(new BufferedInputStream(socket.getInputStream()), Protocol.MAX_LINE_BYTES);
            if (line == null) {
                throw new ProtocolException("Device closed the connection without answering");
            }
            return Frame.parse(line);
        }
    }

    /** Asks a device who it is. Throws IOException if nobody answers or the answer is not a valid HELLO. */
    public static PeerInfo whoAmI(String host, int port, int connectTimeoutMs, int readTimeoutMs) throws IOException {
        Frame reply = request(host, port, Frame.of(Protocol.WHOAMI), connectTimeoutMs, readTimeoutMs);
        return PeerInfo.fromHello(reply, host);
    }

    public static PeerInfo whoAmI(String host, int port) throws IOException {
        return whoAmI(host, port, Protocol.CONNECT_TIMEOUT_MS, Protocol.READ_TIMEOUT_MS);
    }
}
