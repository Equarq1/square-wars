package org.example;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

public class GameServer {
    public static final int PORT = 5002;
    private static final Map<String, GameRoom> rooms = new ConcurrentHashMap<>();
    private static final Random random = new Random();

    public static void main(String[] args) {
        System.out.println("Territory Server started on port " + PORT + "...");
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket clientSocket = serverSocket.accept();
                new ClientHandler(clientSocket).start();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public static GameRoom createRoom() {
        String code;
        do {
            code = String.valueOf(1000 + random.nextInt(9000));
        } while (rooms.containsKey(code));

        GameRoom room = new GameRoom(code);
        rooms.put(code, room);
        return room;
    }

    public static GameRoom getRoom(String code) {
        return rooms.get(code);
    }

    public static void removeRoom(String code) {
        rooms.remove(code);
    }
}
