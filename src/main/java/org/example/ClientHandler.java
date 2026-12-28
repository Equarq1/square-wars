package org.example;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class ClientHandler extends Thread {
    private final Socket socket;
    private PrintWriter writer;
    private BufferedReader reader;
    private GameRoom room;
    private int playerId = -1;
    private String playerName = "Игрок";
    private volatile boolean running = true;

    public ClientHandler(Socket socket) {
        this.socket = socket;
    }

    public int getPlayerId() {
        return playerId;
    }

    public void setPlayerId(int playerId) {
        this.playerId = playerId;
    }

    public String getPlayerName() {
        return playerName;
    }

    @Override
    public void run() {
        try {
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            writer = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);

            String line;
            while (running && (line = reader.readLine()) != null) {
                handleMessage(line);
            }
        } catch (IOException ignored) {
        } finally {
            if (room != null) {
                room.removePlayer(this);
            }
            closeConnection();
        }
    }

    private void handleMessage(String message) {
        MessageType type = MessageType.fromLine(message);
        if (type == null) {
            return;
        }

        switch (type) {
            case ROOM -> {
                String[] parts = message.split(":", 4);
                if (parts.length >= 3 && parts[1].equals("CREATE")) {
                    this.playerName = parts[2].isBlank() ? "Игрок 1" : parts[2].trim();
                    this.room = GameServer.createRoom();
                    room.addPlayer(this);
                } else if (parts.length >= 4 && parts[1].equals("JOIN")) {
                    String code = parts[2].trim();
                    this.playerName = parts[3].isBlank() ? "Игрок" : parts[3].trim();
                    GameRoom target = GameServer.getRoom(code);
                    if (target == null) {
                        send(MessageType.ROOM + ":ERROR:Комната с кодом " + code + " не найдена");
                    } else if (!target.addPlayer(this)) {
                        send(MessageType.ROOM + ":ERROR:Комната заполнена или игра уже началась");
                    } else {
                        this.room = target;
                    }
                }
            }
            case READY -> {
                if (room != null) {
                    room.setReady(this);
                }
            }
            case MOVE -> {
                if (room != null) {
                    String[] parts = message.split(":");
                    if (parts.length == 3) {
                        int row = Integer.parseInt(parts[1]);
                        int col = Integer.parseInt(parts[2]);
                        room.submitMove(this, row, col);
                    }
                }
            }
            case END -> {
                if (room != null) {
                    room.forceEnd(this);
                }
                closeConnection();
            }
            case CHAT_MESSAGE -> {
                String[] parts = message.split(":", 2);
                if (room != null && parts.length == 2 && !parts[1].isBlank()) {
                    room.broadcastChat(playerName, parts[1]);
                }
            }
            case CHAT_BROADCAST -> {
            }
        }
    }

    public void send(String message) {
        if (writer != null && running) {
            writer.println(message);
        }
    }

    public void closeConnection() {
        running = false;
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {}
        if (writer != null) {
            writer.close();
        }
    }
}
