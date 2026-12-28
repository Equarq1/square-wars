package org.example;

import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class GameClient extends Application {
    private static final int SIZE = 9;
    private static final int CELL = 50;

    private final String serverHost;
    private final String playerName;
    private final boolean isCreate;
    private String roomCode;

    private Socket socket;
    private PrintWriter writer;
    private BufferedReader reader;
    private Thread readerThread;
    private volatile boolean running = true;

    private int myPlayerId = -1;
    private boolean gameStarted = false;
    private boolean gameEnded = false;
    private boolean moveSubmitted = false;
    private int selectedRow = -1;
    private int selectedCol = -1;
    private int moveProgress = 0;

    private final int[][] board = new int[SIZE][SIZE];
    private final int[][] blocked = new int[SIZE][SIZE];
    private final double[][] flashAnim = new double[SIZE][SIZE];

    private Canvas boardCanvas;
    private Canvas compassCanvas;
    private AnimationTimer animationTimer;

    private Label roomLabel;
    private Label playerRoleLabel;
    private Label statusLabel;
    private Label scoreLabel;
    private Label lobbyPlayersLabel;
    private TextArea chatArea;
    private TextField messageInput;
    private Button readyButton;
    private Stage primaryStage;

    public GameClient(String serverHost, String playerName, boolean isCreate, String roomCode) {
        this.serverHost = serverHost;
        this.playerName = playerName;
        this.isCreate = isCreate;
        this.roomCode = roomCode;
    }

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;

        roomLabel = new Label("Подключение...");
        roomLabel.setFont(Font.font("System", FontWeight.BOLD, 16));

        playerRoleLabel = new Label("Цвет: -");
        playerRoleLabel.setFont(Font.font("System", FontWeight.BOLD, 14));

        compassCanvas = new Canvas(56, 56);
        statusLabel = new Label("Ожидание игроков в лобби...");
        statusLabel.setFont(Font.font("System", FontWeight.BOLD, 14));

        HBox topBar = new HBox(16, compassCanvas, new VBox(4, roomLabel, playerRoleLabel, statusLabel));
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.setPadding(new Insets(12));
        topBar.setStyle("-fx-background-color: #e2e8f0;");

        boardCanvas = new Canvas(SIZE * CELL, SIZE * CELL);
        boardCanvas.setOnMouseClicked(e -> handleBoardClick(e.getX(), e.getY()));

        scoreLabel = new Label("Счёт: Красный 1  |  Синий 1  |  Зелёный 1");
        scoreLabel.setFont(Font.font("System", FontWeight.BOLD, 14));

        readyButton = new Button("Готов");
        readyButton.setStyle("-fx-background-color: #10b981; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 8 18; -fx-background-radius: 6;");
        readyButton.setOnAction(e -> send(MessageType.READY.name()));

        Button endButton = new Button("Завершить игру");
        endButton.setStyle("-fx-background-color: #ef4444; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 8 18; -fx-background-radius: 6;");
        endButton.setOnAction(e -> {
            if (gameStarted && !gameEnded) {
                send(MessageType.END.name());
            }
            closeConnection();
            stage.close();
        });

        HBox buttonsBox = new HBox(12, readyButton, endButton);
        buttonsBox.setAlignment(Pos.CENTER);

        VBox centerBox = new VBox(12, scoreLabel, boardCanvas, buttonsBox);
        centerBox.setAlignment(Pos.CENTER);
        centerBox.setPadding(new Insets(14));

        lobbyPlayersLabel = new Label("Игроки в комнате:\n-");
        lobbyPlayersLabel.setStyle("-fx-background-color: #ffffff; -fx-padding: 8; -fx-border-color: #cbd5e1; -fx-border-radius: 6;");
        lobbyPlayersLabel.setMaxWidth(Double.MAX_VALUE);

        chatArea = new TextArea();
        chatArea.setEditable(false);
        chatArea.setWrapText(true);
        chatArea.setPrefHeight(300);

        messageInput = new TextField();
        messageInput.setPromptText("Сообщение в чат...");
        messageInput.setOnAction(e -> sendChat());

        Button sendButton = new Button("Отправить");
        sendButton.setStyle("-fx-background-color: #3b82f6; -fx-text-fill: white; -fx-font-weight: bold;");
        sendButton.setOnAction(e -> sendChat());

        HBox chatInputBox = new HBox(6, messageInput, sendButton);
        VBox rightBox = new VBox(10, lobbyPlayersLabel, new Label("Чат комнаты:"), chatArea, chatInputBox);
        rightBox.setPadding(new Insets(14));
        rightBox.setPrefWidth(300);
        rightBox.setStyle("-fx-background-color: #f1f5f9;");

        BorderPane root = new BorderPane();
        root.setTop(topBar);
        root.setCenter(centerBox);
        root.setRight(rightBox);

        Scene scene = new Scene(root, 840, 620);
        stage.setScene(scene);
        stage.setMinWidth(780);
        stage.setMinHeight(580);
        stage.setTitle("Square Wars — " + playerName);
        stage.centerOnScreen();
        stage.setOnCloseRequest(e -> {
            if (gameStarted && !gameEnded) {
                send(MessageType.END.name());
            }
            closeConnection();
        });
        stage.show();

        startAnimations();
        connectToServer();
    }

    private void connectToServer() {
        try {
            socket = new Socket(serverHost, GameServer.PORT);
            writer = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

            readerThread = new Thread(() -> {
                try {
                    String line;
                    while (running && (line = reader.readLine()) != null) {
                        final String msg = line;
                        Platform.runLater(() -> processMessage(msg));
                    }
                } catch (IOException ignored) {
                }
            });
            readerThread.setDaemon(true);
            readerThread.start();

            if (isCreate) {
                send(MessageType.ROOM + ":CREATE:" + playerName);
            } else {
                send(MessageType.ROOM + ":JOIN:" + roomCode + ":" + playerName);
            }
        } catch (IOException e) {
            statusLabel.setText("Не удалось подключиться к серверу!");
            Alert alert = new Alert(Alert.AlertType.ERROR, "Сервер недоступен (" + serverHost + ":" + GameServer.PORT + ")");
            alert.showAndWait();
        }
    }

    private void processMessage(String message) {
        MessageType type = MessageType.fromLine(message);
        if (type == null) {
            return;
        }

        switch (type) {
            case ROOM -> {
                String[] parts = message.split(":");
                if (parts[1].equals("JOINED")) {
                    this.roomCode = parts[2];
                    this.myPlayerId = Integer.parseInt(parts[3]);
                    roomLabel.setText("Комната: " + roomCode);
                    String[] colorNames = {"", "Красный (верх-лево)", "Синий (верх-право)", "Зелёный (низ-право)"};
                    playerRoleLabel.setText("Вы: Игрок " + myPlayerId + " — " + colorNames[myPlayerId]);
                    playerRoleLabel.setTextFill(getPlayerColor(myPlayerId));
                } else if (parts[1].equals("STATE")) {
                    StringBuilder sb = new StringBuilder("Игроки в комнате " + parts[2] + ":\n");
                    for (int i = 1; i <= 3; i++) {
                        String[] info = parts[2 + i].split("\\|");
                        String status = info[1].equals("READY") ? "ГОТОВ" : "не готов";
                        sb.append(i).append(". ").append(info[0]).append(" [").append(status).append("]\n");
                    }
                    lobbyPlayersLabel.setText(sb.toString().trim());
                } else if (parts[1].equals("ERROR")) {
                    Alert alert = new Alert(Alert.AlertType.ERROR, parts[2]);
                    alert.showAndWait();
                    closeConnection();
                    primaryStage.close();
                }
            }
            case READY -> {
                if (message.equals(MessageType.READY + ":START")) {
                    gameStarted = true;
                    readyButton.setDisable(true);
                    statusLabel.setText("Игра началась! Сделайте свой ход.");
                }
            }
            case MOVE -> {
                String[] parts = message.split(":", 8);
                if (parts[1].equals("PROGRESS")) {
                    moveProgress = Integer.parseInt(parts[2]);
                    if (moveSubmitted) {
                        statusLabel.setText("Ваш ход принят. Ждём остальных (" + moveProgress + "/3)...");
                    }
                } else if (parts[1].equals("STATE")) {
                    String boardStr = parts[3];
                    String blockedStr = parts[4];
                    for (int r = 0; r < SIZE; r++) {
                        for (int c = 0; c < SIZE; c++) {
                            int val = boardStr.charAt(r * SIZE + c) - '0';
                            if (board[r][c] != val) {
                                flashAnim[r][c] = 1.0;
                            }
                            board[r][c] = val;
                            blocked[r][c] = blockedStr.charAt(r * SIZE + c) - '0';
                        }
                    }
                    String[] sc = parts[5].split(",");
                    scoreLabel.setText("Счёт: Красный " + sc[0] + "  |  Синий " + sc[1] + "  |  Зелёный " + sc[2]);
                    moveProgress = Integer.parseInt(parts[6]);
                    moveSubmitted = false;
                    selectedRow = -1;
                    selectedCol = -1;

                    if (!hasAnyValidMove(myPlayerId)) {
                        moveSubmitted = true;
                        statusLabel.setText("У вас нет доступных ходов — автопропуск.");
                    } else {
                        statusLabel.setText(parts[7]);
                    }
                }
            }
            case END -> {
                if (gameEnded) return;
                gameEnded = true;
                drawBoard(System.nanoTime());
                closeConnection();

                String[] parts = message.split(":", 4);
                int winnerId = Integer.parseInt(parts[1]);
                String[] sc = parts[2].split(",");
                String reason = parts[3];

                String titleText;
                if (winnerId == 0) {
                    titleText = "Ничья!";
                } else if (winnerId == myPlayerId) {
                    titleText = "Вы победили!";
                } else {
                    titleText = "Вы проиграли! Победил Игрок " + winnerId;
                }
                statusLabel.setText(titleText);

                Alert resultAlert = new Alert(Alert.AlertType.INFORMATION);
                resultAlert.initOwner(primaryStage);
                resultAlert.setTitle("Игра окончена");
                resultAlert.setHeaderText(titleText);
                resultAlert.setContentText(reason + "\nИтоговый счёт — Красный: " + sc[0]
                        + ", Синий: " + sc[1] + ", Зелёный: " + sc[2]);
                resultAlert.setOnHidden(e -> {
                    if (primaryStage != null) {
                        primaryStage.close();
                    }
                });
                resultAlert.show();
            }
            case CHAT_BROADCAST -> {
                String[] parts = message.split(":", 2);
                if (parts.length == 2) {
                    chatArea.appendText(parts[1] + "\n");
                }
            }
            case CHAT_MESSAGE -> {
            }
        }
    }

    private void handleBoardClick(double x, double y) {
        if (!gameStarted || gameEnded || moveSubmitted) return;
        int col = (int) (x / CELL);
        int row = (int) (y / CELL);
        if (!isValidMove(row, col)) {
            statusLabel.setText("Нельзя выбрать эту клетку! Нужна соседняя по стороне (или больше 8-соседей для атаки).");
            return;
        }
        selectedRow = row;
        selectedCol = col;
        moveSubmitted = true;
        send(MessageType.MOVE + ":" + row + ":" + col);
        statusLabel.setText("Вы выбрали (" + (row + 1) + "," + (col + 1) + "). Ожидание других игроков...");
    }

    private boolean isValidMove(int r, int c) {
        if (r < 0 || r >= SIZE || c < 0 || c >= SIZE) return false;
        if (blocked[r][c] > 0 || board[r][c] == myPlayerId) return false;

        boolean hasOrtho = (r > 0 && board[r - 1][c] == myPlayerId)
                || (r < SIZE - 1 && board[r + 1][c] == myPlayerId)
                || (c > 0 && board[r][c - 1] == myPlayerId)
                || (c < SIZE - 1 && board[r][c + 1] == myPlayerId);
        if (!hasOrtho) return false;

        int owner = board[r][c];
        if (owner != 0) {
            return countNeighbors8(myPlayerId, r, c) > countNeighbors8(owner, r, c);
        }
        return true;
    }

    private boolean hasAnyValidMove(int playerId) {
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (isValidMove(r, c)) return true;
            }
        }
        return false;
    }

    private int countNeighbors8(int playerId, int r, int c) {
        int count = 0;
        for (int dr = -1; dr <= 1; dr++) {
            for (int dc = -1; dc <= 1; dc++) {
                if (dr == 0 && dc == 0) continue;
                int nr = r + dr;
                int nc = c + dc;
                if (nr >= 0 && nr < SIZE && nc >= 0 && nc < SIZE && board[nr][nc] == playerId) {
                    count++;
                }
            }
        }
        return count;
    }

    private void startAnimations() {
        animationTimer = new AnimationTimer() {
            private double angle = 0;

            @Override
            public void handle(long now) {
                angle = (angle + 2.5) % 360;
                drawCompass(angle);
                drawBoard(now);
            }
        };
        animationTimer.start();
    }

    private void drawCompass(double angle) {
        GraphicsContext gc = compassCanvas.getGraphicsContext2D();
        double w = compassCanvas.getWidth();
        double h = compassCanvas.getHeight();
        gc.clearRect(0, 0, w, h);

        gc.setFill(Color.WHITE);
        gc.fillOval(4, 4, w - 8, h - 8);
        gc.setStroke(Color.web("#94a3b8"));
        gc.setLineWidth(3);
        gc.strokeOval(4, 4, w - 8, h - 8);

        if (gameStarted && !gameEnded) {
            gc.setStroke(getPlayerColor(myPlayerId));
            gc.setLineWidth(5);
            gc.strokeArc(6, 6, w - 12, h - 12, 90, -moveProgress * 120.0, javafx.scene.shape.ArcType.OPEN);

            double rad = Math.toRadians(angle);
            double cx = w / 2.0;
            double cy = h / 2.0;
            gc.setStroke(Color.web("#0f172a"));
            gc.setLineWidth(2.5);
            gc.strokeLine(cx, cy, cx + Math.cos(rad) * 14, cy + Math.sin(rad) * 14);
        }
    }

    private void drawBoard(long now) {
        GraphicsContext gc = boardCanvas.getGraphicsContext2D();
        double pulse = 0.5 + 0.5 * Math.sin(now / 150_000_000.0);

        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                double x = c * CELL;
                double y = r * CELL;

                gc.setFill(getCellColor(board[r][c]));
                gc.fillRect(x, y, CELL, CELL);

                if (flashAnim[r][c] > 0) {
                    gc.setFill(Color.rgb(255, 255, 255, flashAnim[r][c] * 0.65));
                    gc.fillRect(x + 3, y + 3, CELL - 6, CELL - 6);
                    flashAnim[r][c] = Math.max(0, flashAnim[r][c] - 0.03);
                }

                if (gameStarted && !gameEnded && !moveSubmitted && isValidMove(r, c)) {
                    gc.setFill(getPlayerColor(myPlayerId).deriveColor(0, 1, 1, 0.35 + 0.35 * pulse));
                    gc.fillOval(x + CELL / 2.0 - 6, y + CELL / 2.0 - 6, 12, 12);
                }

                if (blocked[r][c] > 0) {
                    gc.setFill(Color.rgb(15, 23, 42, 0.45));
                    gc.fillRect(x, y, CELL, CELL);
                    gc.setStroke(Color.WHITE);
                    gc.setLineWidth(2);
                    gc.strokeLine(x + 12, y + 12, x + CELL - 12, y + CELL - 12);
                    gc.strokeLine(x + CELL - 12, y + 12, x + 12, y + CELL - 12);
                }

                gc.setStroke(Color.web("#cbd5e1"));
                gc.setLineWidth(1);
                gc.strokeRect(x, y, CELL, CELL);
            }
        }

        if (selectedRow >= 0 && selectedCol >= 0) {
            gc.setStroke(Color.GOLD);
            gc.setLineWidth(2 + 2.5 * pulse);
            gc.strokeRect(selectedCol * CELL + 3, selectedRow * CELL + 3, CELL - 6, CELL - 6);
        }
    }

    private Color getCellColor(int owner) {
        return switch (owner) {
            case 1 -> Color.web("#ef4444");
            case 2 -> Color.web("#3b82f6");
            case 3 -> Color.web("#10b981");
            default -> Color.web("#f8fafc");
        };
    }

    private Color getPlayerColor(int playerId) {
        return switch (playerId) {
            case 1 -> Color.web("#dc2626");
            case 2 -> Color.web("#2563eb");
            case 3 -> Color.web("#059669");
            default -> Color.BLACK;
        };
    }

    private void sendChat() {
        String text = messageInput.getText().trim();
        if (!text.isEmpty()) {
            send(MessageType.CHAT_MESSAGE + ":" + text);
            messageInput.clear();
        }
    }

    private void send(String msg) {
        if (writer != null && running) {
            writer.println(msg);
        }
    }

    private void closeConnection() {
        running = false;
        if (animationTimer != null) {
            animationTimer.stop();
        }
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {}
    }
}
