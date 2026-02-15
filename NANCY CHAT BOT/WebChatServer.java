import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WebChatServer {
    private static final int PORT = 8081;
    private static final Set<WebSocketHandler> clients = new CopyOnWriteArraySet<>();

    public static void main(String[] args) {
        System.out.println("Web Chat Server started on port " + PORT);
        System.out.println("Open http://localhost:" + PORT + " in your browser.");

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket clientSocket = serverSocket.accept();
                new Thread(new ClientHandler(clientSocket)).start();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // Handles initial HTTP connection and upgrades to WebSocket
    private static class ClientHandler implements Runnable {
        private Socket socket;
        private InputStream in;
        private OutputStream out;

        public ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            try {
                in = socket.getInputStream();
                out = socket.getOutputStream();

                @SuppressWarnings("resource") // Scanner closes the socket, but we need it open for WebSocket
                Scanner scanner = new Scanner(in, "UTF-8");
                String data = scanner.useDelimiter("\\r\\n\\r\\n").next();

                Matcher get = Pattern.compile("^GET").matcher(data);

                if (get.find()) {
                    Matcher match = Pattern.compile("Sec-WebSocket-Key: (.*)").matcher(data);
                    if (match.find()) {
                        String key = match.group(1).trim();
                        handleHandshake(key);

                        WebSocketHandler handler = new WebSocketHandler(in, out);
                        clients.add(handler);
                        handler.run();
                        clients.remove(handler);
                    } else {
                        // Simple HTTP Server Logic
                        String[] lines = data.split("\\r\\n");
                        String requestLine = lines[0];
                        String[] requestParts = requestLine.split(" ");
                        String path = requestParts[1];

                        serveFile(path);
                    }
                }
            } catch (Exception e) {
                // e.printStackTrace(); // Ignore connection errors
            } finally {
                try {
                    socket.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }

        private void handleHandshake(String key) throws IOException, NoSuchAlgorithmException {
            byte[] response = ("HTTP/1.1 101 Switching Protocols\r\n"
                    + "Connection: Upgrade\r\n"
                    + "Upgrade: websocket\r\n"
                    + "Sec-WebSocket-Accept: "
                    + Base64.getEncoder()
                            .encodeToString(MessageDigest.getInstance("SHA-1")
                                    .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes("UTF-8")))
                    + "\r\n\r\n").getBytes("UTF-8");
            out.write(response);
        }

        private void serveFile(String path) throws IOException {
            if (path.equals("/"))
                path = "/index.html";

            if (path.contains("..")) {
                send404();
                return;
            }

            File file = new File("." + path);
            if (file.exists() && !file.isDirectory()) {
                String contentType = "text/plain";
                if (path.endsWith(".html"))
                    contentType = "text/html";
                else if (path.endsWith(".css"))
                    contentType = "text/css";
                else if (path.endsWith(".js"))
                    contentType = "application/javascript";
                else if (path.endsWith(".png"))
                    contentType = "image/png";
                else if (path.endsWith(".jpg"))
                    contentType = "image/jpeg";

                byte[] fileContent = java.nio.file.Files.readAllBytes(file.toPath());

                out.write(("HTTP/1.1 200 OK\r\n" +
                        "Content-Type: " + contentType + "\r\n" +
                        "Content-Length: " + fileContent.length + "\r\n" +
                        "\r\n").getBytes("UTF-8"));
                out.write(fileContent);
            } else {
                send404();
            }
        }

        private void send404() throws IOException {
            String msg = "404 Not Found";
            out.write(("HTTP/1.1 404 Not Found\r\n" +
                    "Content-Type: text/plain\r\n" +
                    "Content-Length: " + msg.length() + "\r\n" +
                    "\r\n" + msg).getBytes("UTF-8"));
        }
    }

    // Handles the WebSocket communication
    private static class WebSocketHandler {
        private InputStream in;
        private OutputStream out;

        public WebSocketHandler(InputStream in, OutputStream out) {
            this.in = in;
            this.out = out;
        }

        public void run() {
            try {
                while (true) {
                    int b = in.read();
                    if (b == -1)
                        break;

                    int opcode = b & 0x0F;

                    if (opcode == 8) { // Close frame
                        break;
                    }

                    int len = in.read();
                    boolean masked = (len & 0x80) != 0;
                    len &= 0x7F;

                    if (len == 126) {
                        len = ((in.read() & 0xFF) << 8) | (in.read() & 0xFF);
                    } else if (len == 127) {
                        // Skip huge messages for this demo
                        in.skip(8);
                        len = 0;
                    }

                    byte[] key = new byte[4];
                    if (masked) {
                        in.read(key, 0, 4);
                    }

                    byte[] message = new byte[len];
                    in.read(message, 0, len);

                    if (masked) {
                        for (int i = 0; i < len; i++) {
                            message[i] = (byte) (message[i] ^ key[i % 4]);
                        }
                    }

                    if (opcode == 1) { // Text frame
                        String msg = new String(message, StandardCharsets.UTF_8);
                        broadcast(msg, this); // Send to others only

                        // Check if message is for Nancy
                        // Always trigger AI for this demo
                        handleGeminiChat(msg);
                    }
                }
            } catch (IOException e) {
                // Disconnected
            }
        }

        private static void broadcast(String message, WebSocketHandler sender) {
            for (WebSocketHandler client : clients) {
                if (client != sender) {
                    client.sendMessage(message);
                }
            }
        }

        private void handleGeminiChat(String userMessage) {
            new Thread(() -> {
                try {
                    String prompt = userMessage.trim();
                    // Check if the message is from the user (contains ": ")
                    if (prompt.contains(": ")) {
                        prompt = prompt.substring(prompt.indexOf(": ") + 2);
                    }

                    if (prompt.isEmpty())
                        return;

                    String response = callGeminiAPI(prompt);
                    broadcast("Nancy: " + response, null); // Pass null as sender so everyone (including us) sees AI
                                                           // response
                } catch (Exception e) {
                    broadcast("Nancy: Error - " + e.getMessage(), null);
                }
            }).start();
        }

        private String callGeminiAPI(String prompt) throws IOException, URISyntaxException {
            String apiKey = "AIzaSyAUvzjurl8_xEl95mzWBfaan-efPSKoCv0";
            String apiUrl = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key="
                    + apiKey;

            URL url = new URI(apiUrl).toURL();
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);

            // Inject Persona
            String systemInstruction = "System: You are Nancy, a helpful female AI assistant. Your birthdate is January 16, 2006. You are kind and smart. Always answer as Nancy. ";
            String fullPrompt = systemInstruction + "User: " + prompt;

            // Construct JSON Payload safely
            String jsonInputString = "{"
                    + "\"contents\": [{"
                    + "\"parts\":[{\"text\": \"" + escapeJson(fullPrompt) + "\"}]"
                    + "}]"
                    + "}";

            try (OutputStream os = conn.getOutputStream()) {
                byte[] input = jsonInputString.getBytes("utf-8");
                os.write(input, 0, input.length);
            }

            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                return "I couldn't reach the AI server (HTTP " + responseCode + "). Did you set the API Key?";
            }

            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "utf-8"))) {
                StringBuilder response = new StringBuilder();
                String responseLine;
                while ((responseLine = br.readLine()) != null) {
                    response.append(responseLine.trim());
                }
                return extractTextFromGeminiResponse(response.toString());
            }
        }

        private String extractTextFromGeminiResponse(String json) {
            // Simple manual JSON parsing to avoid dependencies
            // Targeted pattern: "text": "..."
            String marker = "\"text\": \"";
            int startIndex = json.indexOf(marker);
            if (startIndex != -1) {
                startIndex += marker.length();
                int endIndex = json.indexOf("\"", startIndex);

                // Handle escaped quotes if simple parsing fails (basic attempt)
                while (json.charAt(endIndex - 1) == '\\') {
                    endIndex = json.indexOf("\"", endIndex + 1);
                }

                String text = json.substring(startIndex, endIndex);
                return unescapeJson(text);
            }
            return "I'm speechless.";
        }

        private String escapeJson(String text) {
            return text.replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r");
        }

        private String unescapeJson(String text) {
            return text.replace("\\n", "\n")
                    .replace("\\r", "\r")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
        }

        public synchronized void sendMessage(String message) {
            try {
                byte[] rawData = message.getBytes(StandardCharsets.UTF_8);
                int frameCount = 0;
                byte[] frame = new byte[10];

                frame[0] = (byte) 129; // FIN + Text

                if (rawData.length <= 125) {
                    frame[1] = (byte) rawData.length;
                    frameCount = 2;
                } else if (rawData.length >= 126 && rawData.length <= 65535) {
                    frame[1] = (byte) 126;
                    frame[2] = (byte) ((rawData.length >> 8) & 0xFF);
                    frame[3] = (byte) (rawData.length & 0xFF);
                    frameCount = 4;
                }

                out.write(frame, 0, frameCount);
                out.write(rawData);
                out.flush();
            } catch (IOException e) {
                System.err.println("Error sending message: " + e.getMessage());
            }
        }
    }
}
