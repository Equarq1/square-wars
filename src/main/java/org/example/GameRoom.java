package org.example;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class GameRoom {
    public static final int SIZE = 9;
    public static final int MAX_PLAYERS = 3;

    private final String code;
    private final ClientHandler[] players = new ClientHandler[MAX_PLAYERS];
    private final boolean[] ready = new boolean[MAX_PLAYERS];

    private final int[][] board = new int[SIZE][SIZE];
    private final int[][] blocked = new int[SIZE][SIZE];

    private final boolean[] hasMoved = new boolean[MAX_PLAYERS];
    private final int[] moveRow = new int[MAX_PLAYERS];
    private final int[] moveCol = new int[MAX_PLAYERS];

    private boolean gameStarted = false;
    private boolean gameEnded = false;
    private int turn = 1;

    public GameRoom(String code) {
        this.code = code;
        board[0][0] = 1;
        board[0][SIZE - 1] = 2;
        board[SIZE - 1][SIZE - 1] = 3;
    }

    public synchronized boolean addPlayer(ClientHandler client) {
        if (gameStarted || gameEnded) {
            return false;
        }
        for (int i = 0; i < MAX_PLAYERS; i++) {
            if (players[i] == null) {
                players[i] = client;
                ready[i] = false;
                client.setPlayerId(i + 1);
                client.send(MessageType.ROOM + ":JOINED:" + code + ":" + (i + 1));
                broadcastRoomState();
                broadcastChat("Система", client.getPlayerName() + " присоединился к комнате.");
                return true;
            }
        }
        return false;
    }

    public synchronized void removePlayer(ClientHandler client) {
        int idx = client.getPlayerId() - 1;
        if (idx < 0 || idx >= MAX_PLAYERS || players[idx] != client) {
            return;
        }
        players[idx] = null;
        ready[idx] = false;

        if (gameEnded) {
            return;
        }

        if (gameStarted) {
            gameEnded = true;
            int[] scores = countScores();
            int winner = findWinner(scores);
            broadcast(MessageType.END + ":" + winner + ":" + scores[1] + "," + scores[2] + "," + scores[3]
                    + ":Игрок " + client.getPlayerName() + " вышел из игры");
            GameServer.removeRoom(code);
        } else {
            broadcastRoomState();
            broadcastChat("Система", client.getPlayerName() + " покинул комнату.");
            if (countPlayers() == 0) {
                GameServer.removeRoom(code);
            }
        }
    }

    public synchronized void setReady(ClientHandler client) {
        if (gameStarted || gameEnded) return;
        int idx = client.getPlayerId() - 1;
        if (idx < 0 || idx >= MAX_PLAYERS) return;

        ready[idx] = !ready[idx];
        broadcastRoomState();

        if (countPlayers() == MAX_PLAYERS && ready[0] && ready[1] && ready[2]) {
            gameStarted = true;
            broadcast(MessageType.READY + ":START");
            broadcastBoardState("Игра началась! Выберите соседнюю клетку.");
        }
    }

    public synchronized void submitMove(ClientHandler client, int row, int col) {
        if (!gameStarted || gameEnded) return;
        int idx = client.getPlayerId() - 1;
        if (idx < 0 || idx >= MAX_PLAYERS || hasMoved[idx]) return;

        int playerId = idx + 1;
        if (row != -1 && !isValidMove(board, playerId, row, col)) {
            return;
        }

        hasMoved[idx] = true;
        moveRow[idx] = row;
        moveCol[idx] = col;

        int movedCount = (hasMoved[0] ? 1 : 0) + (hasMoved[1] ? 1 : 0) + (hasMoved[2] ? 1 : 0);
        if (movedCount < MAX_PLAYERS) {
            broadcast(MessageType.MOVE + ":PROGRESS:" + movedCount);
        } else {
            resolveTurn();
        }
    }

    private void resolveTurn() {
        int[][] prev = new int[SIZE][SIZE];
        int[][] next = new int[SIZE][SIZE];
        for (int r = 0; r < SIZE; r++) {
            System.arraycopy(board[r], 0, prev[r], 0, SIZE);
            System.arraycopy(board[r], 0, next[r], 0, SIZE);
        }

        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (blocked[r][c] > 0) {
                    blocked[r][c]--;
                }
            }
        }

        Map<String, List<Integer>> claims = new HashMap<>();
        for (int i = 0; i < MAX_PLAYERS; i++) {
            if (moveRow[i] >= 0 && moveCol[i] >= 0) {
                String key = moveRow[i] + "," + moveCol[i];
                claims.computeIfAbsent(key, k -> new ArrayList<>()).add(i + 1);
            }
        }

        StringBuilder notes = new StringBuilder();
        for (Map.Entry<String, List<Integer>> entry : claims.entrySet()) {
            String[] rc = entry.getKey().split(",");
            int r = Integer.parseInt(rc[0]);
            int c = Integer.parseInt(rc[1]);
            List<Integer> claimants = entry.getValue();

            if (claimants.size() == 1) {
                int p = claimants.get(0);
                if (isValidMove(prev, p, r, c)) {
                    next[r][c] = p;
                }
            } else {
                int bestPlayer = -1;
                int bestNeighbors = -1;
                boolean tie = false;

                for (int p : claimants) {
                    int n = countNeighbors8(prev, p, r, c);
                    if (n > bestNeighbors) {
                        bestNeighbors = n;
                        bestPlayer = p;
                        tie = false;
                    } else if (n == bestNeighbors) {
                        tie = true;
                    }
                }

                int owner = prev[r][c];
                if (!tie && (owner == 0 || bestNeighbors > countNeighbors8(prev, owner, r, c))) {
                    next[r][c] = bestPlayer;
                    notes.append("Конфликт (").append(r + 1).append(",").append(c + 1)
                         .append(") выиграл Игрок ").append(bestPlayer).append(". ");
                } else {
                    blocked[r][c] = 2;
                    notes.append("Ничья в (").append(r + 1).append(",").append(c + 1)
                         .append(") — блок на 2 хода. ");
                }
            }
        }

        for (int r = 0; r < SIZE; r++) {
            System.arraycopy(next[r], 0, board[r], 0, SIZE);
        }

        for (int i = 0; i < MAX_PLAYERS; i++) {
            hasMoved[i] = false;
        }

        int[] scores = countScores();
        boolean allFull = (scores[0] == 0);
        boolean anyMoveLeft = hasAnyValidMove(board, 1) || hasAnyValidMove(board, 2) || hasAnyValidMove(board, 3);

        if (allFull || !anyMoveLeft) {
            gameEnded = true;
            String reason = allFull ? "Всё поле закрашено!" : "Доступных ходов больше нет!";
            broadcastBoardState(reason);
            int winner = findWinner(scores);
            broadcast(MessageType.END + ":" + winner + ":" + scores[1] + "," + scores[2] + "," + scores[3] + ":" + reason);
            GameServer.removeRoom(code);
            return;
        }

        turn++;
        for (int i = 0; i < MAX_PLAYERS; i++) {
            if (!hasAnyValidMove(board, i + 1)) {
                hasMoved[i] = true;
                moveRow[i] = -1;
                moveCol[i] = -1;
            }
        }

        String info = notes.length() > 0 ? notes.toString().trim() : "Ход " + turn + " — выберите клетку.";
        broadcastBoardState(info);
    }

    public synchronized void forceEnd(ClientHandler initiator) {
        if (gameEnded) return;

        if (!gameStarted) {
            removePlayer(initiator);
            return;
        }
        gameEnded = true;
        int[] scores = countScores();
        int winner = findWinner(scores);
        broadcast(MessageType.END + ":" + winner + ":" + scores[1] + "," + scores[2] + "," + scores[3]
                + ":Игра завершена игроком " + initiator.getPlayerName());
        GameServer.removeRoom(code);
    }

    private boolean isValidMove(int[][] grid, int playerId, int r, int c) {
        if (r < 0 || r >= SIZE || c < 0 || c >= SIZE) return false;
        if (blocked[r][c] > 0) return false;
        if (grid[r][c] == playerId) return false;

        boolean hasOrtho = (r > 0 && grid[r - 1][c] == playerId)
                || (r < SIZE - 1 && grid[r + 1][c] == playerId)
                || (c > 0 && grid[r][c - 1] == playerId)
                || (c < SIZE - 1 && grid[r][c + 1] == playerId);
        if (!hasOrtho) return false;

        int owner = grid[r][c];
        if (owner != 0) {
            return countNeighbors8(grid, playerId, r, c) > countNeighbors8(grid, owner, r, c);
        }
        return true;
    }

    private boolean hasAnyValidMove(int[][] grid, int playerId) {
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (isValidMove(grid, playerId, r, c)) {
                    return true;
                }
            }
        }
        return false;
    }

    private int countNeighbors8(int[][] grid, int playerId, int r, int c) {
        int count = 0;
        for (int dr = -1; dr <= 1; dr++) {
            for (int dc = -1; dc <= 1; dc++) {
                if (dr == 0 && dc == 0) continue;
                int nr = r + dr;
                int nc = c + dc;
                if (nr >= 0 && nr < SIZE && nc >= 0 && nc < SIZE && grid[nr][nc] == playerId) {
                    count++;
                }
            }
        }
        return count;
    }

    private int[] countScores() {
        int[] scores = new int[4];
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                scores[board[r][c]]++;
            }
        }
        return scores;
    }

    private int findWinner(int[] scores) {
        int max = Math.max(scores[1], Math.max(scores[2], scores[3]));
        int winner = 0;
        int countMax = 0;
        for (int p = 1; p <= 3; p++) {
            if (scores[p] == max) {
                winner = p;
                countMax++;
            }
        }
        return countMax == 1 ? winner : 0;
    }

    private int countPlayers() {
        int c = 0;
        for (ClientHandler p : players) {
            if (p != null) c++;
        }
        return c;
    }

    private void broadcastRoomState() {
        StringBuilder sb = new StringBuilder(MessageType.ROOM + ":STATE:").append(code);
        for (int i = 0; i < MAX_PLAYERS; i++) {
            sb.append(":");
            if (players[i] == null) {
                sb.append("Ожидание...|WAIT");
            } else {
                sb.append(players[i].getPlayerName().replace(":", " "))
                  .append("|")
                  .append(ready[i] ? "READY" : "WAIT");
            }
        }
        broadcast(sb.toString());
    }

    private void broadcastBoardState(String info) {
        StringBuilder boardStr = new StringBuilder(SIZE * SIZE);
        StringBuilder blockedStr = new StringBuilder(SIZE * SIZE);
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                boardStr.append(board[r][c]);
                blockedStr.append(blocked[r][c]);
            }
        }
        int[] s = countScores();
        int autoMoved = (hasMoved[0] ? 1 : 0) + (hasMoved[1] ? 1 : 0) + (hasMoved[2] ? 1 : 0);
        broadcast(MessageType.MOVE + ":STATE:" + turn + ":" + boardStr + ":" + blockedStr + ":"
                + s[1] + "," + s[2] + "," + s[3] + ":" + autoMoved + ":" + info.replace(":", " "));
    }

    public synchronized void broadcastChat(String sender, String text) {
        broadcast(MessageType.CHAT_BROADCAST + ":[" + sender + "]: " + text);
    }

    private void broadcast(String message) {
        for (ClientHandler player : players) {
            if (player != null) {
                player.send(message);
            }
        }
    }
}
