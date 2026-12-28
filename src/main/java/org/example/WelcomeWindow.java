package org.example;

import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

public class WelcomeWindow extends Application {

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage primaryStage) {
        VBox layout = new VBox(12);
        layout.setAlignment(Pos.CENTER);
        layout.setPadding(new Insets(24));
        layout.setStyle("-fx-background-color: #f8fafc;");

        Label title = new Label("Square Wars");
        title.setFont(Font.font("System", FontWeight.BOLD, 22));

        Label subtitle = new Label("Сетевая игра на 3 игроков");
        subtitle.setStyle("-fx-text-fill: #475569;");

        TextField nameField = new TextField();
        nameField.setMaxWidth(240);
        nameField.setPromptText("Ваше имя (например, Эдуард)");

        TextField hostField = new TextField("127.0.0.1");
        hostField.setMaxWidth(240);
        hostField.setPromptText("IP сервера");

        TextField joinCodeField = new TextField();
        joinCodeField.setMaxWidth(240);
        joinCodeField.setPromptText("Код комнаты (4 цифры)");

        Button createButton = new Button("Создать новую комнату");
        createButton.setMaxWidth(240);
        createButton.setStyle("-fx-background-color: #10b981; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 8 14; -fx-background-radius: 6;");
        createButton.setOnAction(e -> {
            String host = hostField.getText().isBlank() ? "127.0.0.1" : hostField.getText().trim();
            String name = nameField.getText().isBlank() ? "Хост" : nameField.getText().trim();
            openGameWindow(host, name, true, "");
        });

        Button joinButton = new Button("Присоединиться по коду");
        joinButton.setMaxWidth(240);
        joinButton.setStyle("-fx-background-color: #3b82f6; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 8 14; -fx-background-radius: 6;");
        joinButton.setOnAction(e -> {
            String code = joinCodeField.getText().trim();
            if (code.isEmpty()) {
                Alert alert = new Alert(Alert.AlertType.WARNING, "Введите код комнаты!");
                alert.showAndWait();
                return;
            }
            String host = hostField.getText().isBlank() ? "127.0.0.1" : hostField.getText().trim();
            String name = nameField.getText().isBlank() ? "Игрок" : nameField.getText().trim();
            openGameWindow(host, name, false, code);
        });

        layout.getChildren().addAll(
                title,
                subtitle,
                new Label("Имя игрока:"),
                nameField,
                new Label("Адрес сервера:"),
                hostField,
                createButton,
                new Label("Или подключитесь по коду:"),
                joinCodeField,
                joinButton
        );

        Scene scene = new Scene(layout, 380, 440);
        primaryStage.setScene(scene);
        primaryStage.setTitle("Square Wars — Вход");
        primaryStage.centerOnScreen();
        primaryStage.show();
    }

    private void openGameWindow(String host, String name, boolean isCreate, String roomCode) {
        GameClient client = new GameClient(host, name, isCreate, roomCode);
        Stage stage = new Stage();
        client.start(stage);
    }
}
