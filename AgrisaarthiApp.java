// AgrisaarthiApp.java
// Requires dependencies on classpath:
// - com.zaxxer:HikariCP
// - org.xerial:sqlite-jdbc
// - org.mindrot:jbcrypt

import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;
import javafx.scene.Scene;
import javafx.scene.layout.*;
import javafx.scene.control.*;
import javafx.scene.chart.*;
import javafx.geometry.*;
import javafx.animation.*;
import javafx.util.Duration;
import javafx.concurrent.Task;
import javafx.scene.Node;

import java.sql.*;
import java.util.*;
import java.util.logging.*;
import java.util.regex.Pattern;
import java.time.LocalDate;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import org.mindrot.jbcrypt.BCrypt;

public class AgrisaarthiApp extends Application {
    private static final Logger logger = Logger.getLogger(AgrisaarthiApp.class.getName());

    private Stage primaryStage;
    private DatabaseManager dbManager;
    private User currentUser;
    private SessionManager sessionManager;

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        this.dbManager = new DatabaseManager(); // initializes HikariCP pool & tables
        Platform.setImplicitExit(true);

        primaryStage.setTitle("Agrisaarthi - Smart Agriculture Assistant");
        primaryStage.setMaximized(true);

        showLoginPage();
    }

    @Override
    public void stop() throws Exception {
        if (dbManager != null) dbManager.close();
        logger.info("Agrisaarthi closed.");
        super.stop();
    }

    // -------------------------
    // UI: Login / Signup
    // -------------------------
    private void showLoginPage() {
        VBox root = new VBox(20);
        root.setAlignment(Pos.CENTER);
        root.setStyle("-fx-background-color: linear-gradient(to bottom right, #2E7D32, #66BB6A);");

        Label titleLabel = new Label("🌾 Agrisaarthi");
        titleLabel.setStyle("-fx-font-size: 48px; -fx-font-weight: bold; -fx-text-fill: white;");

        Label subtitleLabel = new Label("Your Smart Agriculture Companion");
        subtitleLabel.setStyle("-fx-font-size: 18px; -fx-text-fill: #E8F5E9;");

        VBox loginBox = new VBox(15);
        loginBox.setAlignment(Pos.CENTER);
        loginBox.setPadding(new Insets(40));
        loginBox.setMaxWidth(420);
        loginBox.setStyle("-fx-background-color: white; -fx-background-radius: 15; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.2), 20, 0, 0, 5);");

        Label loginTitle = new Label("Welcome Back");
        loginTitle.setStyle("-fx-font-size: 24px; -fx-font-weight: bold; -fx-text-fill: #2E7D32;");

        TextField usernameField = new TextField();
        usernameField.setPromptText("Username");
        PasswordField passwordField = new PasswordField();
        passwordField.setPromptText("Password");

        Button loginBtn = createStyledButton("Login", "#2E7D32");
        Button signupBtn = createStyledButton("Sign Up", "#1976D2");

        loginBtn.setOnAction(e -> {
            String username = sanitizeInput(usernameField.getText());
            String password = passwordField.getText();

            if (LoginAttemptManager.isLockedOut(username)) {
                showAlert("Locked Out", "Too many failed attempts. Try again later.");
                return;
            }

            if (isNullOrEmpty(username) || isNullOrEmpty(password)) {
                showAlert("Missing Fields", "Please enter username and password.");
                return;
            }

            Task<Boolean> authTask = new Task<>() {
                @Override protected Boolean call() { return dbManager.authenticateUser(username, password); }
            };

            authTask.setOnSucceeded(ev -> {
                boolean ok = Boolean.TRUE.equals(authTask.getValue());
                LoginAttemptManager.recordAttempt(username, ok);
                if (ok) {
                    currentUser = dbManager.getUser(username);
                    sessionManager = new SessionManager(currentUser);
                    animateTransition(() -> showDashboard());
                } else {
                    showAlert("Login Failed", "Invalid username or password.");
                }
            });

            authTask.setOnFailed(ev -> {
                logger.log(Level.SEVERE, "Authentication task failed", authTask.getException());
                showAlert("Error", "Authentication error. Check logs.");
            });

            new Thread(authTask).start();
        });

        signupBtn.setOnAction(e -> showSignupDialog());

        loginBox.getChildren().addAll(loginTitle, usernameField, passwordField, loginBtn, signupBtn);
        root.getChildren().addAll(titleLabel, subtitleLabel, loginBox);

        FadeTransition fadeIn = new FadeTransition(Duration.millis(700), root);
        fadeIn.setFromValue(0);
        fadeIn.setToValue(1);
        fadeIn.play();

        Scene scene = new Scene(root, 1200, 800);
        primaryStage.setScene(scene);
        primaryStage.show();
    }

    // -------------------------
    // MAIN DASHBOARD
    // -------------------------
    private void showDashboard() {
        if (!ensureSession()) { showLoginPage(); return; }

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #F5F5F5;");

        HBox navbar = new HBox(20);
        navbar.setPadding(new Insets(15, 30, 15, 30));
        navbar.setAlignment(Pos.CENTER_LEFT);
        navbar.setStyle("-fx-background-color: white; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.1), 5, 0, 0, 2);");

        Label appName = new Label("🌾 Agrisaarthi");
        appName.setStyle("-fx-font-size: 24px; -fx-font-weight: bold; -fx-text-fill: #2E7D32;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        String username = currentUser != null ? currentUser.getUsername() : "Guest";
        Label userLabel = new Label("Welcome, " + username);
        userLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #666;");

        Button logoutBtn = createSmallButton("Logout", "#F44336");
        logoutBtn.setOnAction(e -> {
            if (sessionManager != null) sessionManager.logout();
            currentUser = null;
            showLoginPage();
        });

        navbar.getChildren().addAll(appName, spacer, userLabel, logoutBtn);

        // Side menu
        VBox sideMenu = new VBox(10);
        sideMenu.setPadding(new Insets(20));
        sideMenu.setPrefWidth(250);
        sideMenu.setStyle("-fx-background-color: white;");

        Button dashBtn = createMenuButton("📊 Dashboard");
        Button cropPredBtn = createMenuButton("🌱 Crop Prediction");
        Button seasonBtn = createMenuButton("🌤 Seasonal Detection");
        Button profitBtn = createMenuButton("💰 Profitability Calculator");

        dashBtn.setOnAction(e -> showDashboard());
        cropPredBtn.setOnAction(e -> showCropPrediction());
        seasonBtn.setOnAction(e -> showSeasonalDetection());
        profitBtn.setOnAction(e -> showProfitabilityCalculator());

        sideMenu.getChildren().addAll(dashBtn, cropPredBtn, seasonBtn, profitBtn);

        // Main content
        VBox mainContent = new VBox(20);
        mainContent.setPadding(new Insets(30));

        Label dashTitle = new Label("Dashboard Overview");
        dashTitle.setStyle("-fx-font-size: 28px; -fx-font-weight: bold; -fx-text-fill: #333;");

        HBox statsBox = new HBox(20);
        statsBox.getChildren().addAll(
            createStatCard("Total Crops", "24", "#4CAF50"),
            createStatCard("Seasonal Crops", "8", "#2196F3"),
            createStatCard("Avg. Profit", "₹45,000", "#FF9800")
        );

        HBox chartsBox = new HBox(20);
        LineChart<String, Number> trendChart = createSeasonalTrendChart();
        trendChart.setPrefHeight(300);
        PieChart distributionChart = createCropDistributionChart();
        distributionChart.setPrefHeight(300);
        chartsBox.getChildren().addAll(trendChart, distributionChart);
        HBox.setHgrow(trendChart, Priority.ALWAYS);
        HBox.setHgrow(distributionChart, Priority.ALWAYS);

        mainContent.getChildren().addAll(dashTitle, statsBox, chartsBox);

        ScrollPane scrollPane = new ScrollPane(mainContent);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background: transparent;");

        root.setTop(navbar);
        root.setLeft(sideMenu);
        root.setCenter(scrollPane);

        Scene scene = new Scene(root, 1200, 800);
        primaryStage.setScene(scene);
    }

    // -------------------------
    // CROP PREDICTION
    // -------------------------
    private void showCropPrediction() {
        if (!ensureSession()) { showLoginPage(); return; }
        BorderPane root = createMainLayout("Crop Prediction System");

        VBox content = new VBox(20);
        content.setPadding(new Insets(30));

        Label title = new Label("Get Crop Recommendations");
        title.setStyle("-fx-font-size: 24px; -fx-font-weight: bold; -fx-text-fill: #333;");

        GridPane inputGrid = new GridPane();
        inputGrid.setHgap(15);
        inputGrid.setVgap(15);
        inputGrid.setPadding(new Insets(20));
        inputGrid.setStyle("-fx-background-color: white; -fx-background-radius: 10; -fx-padding: 30;");

        ComboBox<String> soilType = createComboBox("Select Soil Type", "Loamy", "Clay", "Sandy", "Black", "Red");
        ComboBox<String> season = createComboBox("Select Season", "Kharif", "Rabi", "Zaid");
        TextField rainfall = createStyledTextField("Rainfall (mm)");
        TextField temperature = createStyledTextField("Temperature (°C)");
        ComboBox<String> state = createComboBox("Select State", "Maharashtra", "Punjab", "Uttar Pradesh", "Tamil Nadu", "Karnataka");

        inputGrid.add(new Label("Soil Type:"), 0, 0);
        inputGrid.add(soilType, 1, 0);
        inputGrid.add(new Label("Season:"), 0, 1);
        inputGrid.add(season, 1, 1);
        inputGrid.add(new Label("Rainfall:"), 0, 2);
        inputGrid.add(rainfall, 1, 2);
        inputGrid.add(new Label("Temperature:"), 0, 3);
        inputGrid.add(temperature, 1, 3);
        inputGrid.add(new Label("State:"), 0, 4);
        inputGrid.add(state, 1, 4);

        Button predictBtn = createStyledButton("Predict Crops", "#4CAF50");

        VBox resultsBox = new VBox(15);
        resultsBox.setPadding(new Insets(20));
        resultsBox.setStyle("-fx-background-color: white; -fx-background-radius: 10;");
        resultsBox.setVisible(false);

        predictBtn.setOnAction(e -> {
            String seasonVal = season.getValue();
            if (isNullOrEmpty(seasonVal)) {
                showAlert("Input Error", "Please select a season.");
                return;
            }

            List<CropRecommendation> recommendations = predictCrops(
                soilType.getValue(), seasonVal, rainfall.getText(), temperature.getText(), state.getValue()
            );

            resultsBox.getChildren().clear();
            Label resultsTitle = new Label("Recommended Crops");
            resultsTitle.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: #2E7D32;");
            resultsBox.getChildren().add(resultsTitle);

            for (CropRecommendation rec : recommendations) resultsBox.getChildren().add(createCropCard(rec));

            BarChart<String, Number> profitChart = createProfitabilityChart(recommendations);
            profitChart.setPrefHeight(250);
            resultsBox.getChildren().add(profitChart);

            // Save recommendations asynchronously (persistence)
            savePredictionResults(recommendations);

            resultsBox.setVisible(true);
        });

        content.getChildren().addAll(title, inputGrid, predictBtn, resultsBox);
        ScrollPane scrollPane = new ScrollPane(content);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background: transparent;");

        root.setCenter(scrollPane);
        Scene scene = new Scene(root, 1200, 800);
        primaryStage.setScene(scene);
    }

    // -------------------------
    // SEASONAL DETECTION
    // -------------------------
    private void showSeasonalDetection() {
        if (!ensureSession()) { showLoginPage(); return; }
        BorderPane root = createMainLayout("Seasonal Detection");

        VBox content = new VBox(20);
        content.setPadding(new Insets(30));

        Label title = new Label("Seasonal Crop Detection");
        title.setStyle("-fx-font-size: 24px; -fx-font-weight: bold; -fx-text-fill: #333;");

        HBox stateBox = new HBox(15);
        stateBox.setAlignment(Pos.CENTER_LEFT);
        ComboBox<String> stateCombo = createComboBox("Select Your State", "Maharashtra", "Punjab", "Uttar Pradesh", "Tamil Nadu", "Karnataka", "Gujarat", "Rajasthan");
        Button detectBtn = createStyledButton("Detect Season & Weather", "#2196F3");
        stateBox.getChildren().addAll(new Label("State:"), stateCombo, detectBtn);

        VBox resultsBox = new VBox(20);
        resultsBox.setPadding(new Insets(30));
        resultsBox.setStyle("-fx-background-color: white; -fx-background-radius: 10;");
        resultsBox.setVisible(false);

        detectBtn.setOnAction(e -> {
            String selectedState = stateCombo.getValue();
            if (selectedState == null) {
                showAlert("Input Required", "Please select a state.");
                return;
            }

            SeasonalData data = detectSeason(selectedState);
            resultsBox.getChildren().clear();

            HBox weatherBox = new HBox(30);
            weatherBox.setAlignment(Pos.CENTER);
            weatherBox.setPadding(new Insets(20));
            weatherBox.setStyle("-fx-background-color: #E3F2FD; -fx-background-radius: 10;");

            VBox tempBox = createWeatherCard("🌡", "Temperature", data.temperature + "°C");
            VBox humidityBox = createWeatherCard("💧", "Humidity", data.humidity + "%");
            VBox rainfallBox = createWeatherCard("🌧", "Rainfall", data.rainfall + " mm");
            weatherBox.getChildren().addAll(tempBox, humidityBox, rainfallBox);

            Label seasonLabel = new Label("Current Season: " + data.season);
            seasonLabel.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #1976D2; -fx-padding: 20 0 10 0;");

            Label cropsLabel = new Label("Suitable Crops for " + data.season + ":");
            cropsLabel.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: #333; -fx-padding: 10 0;");

            FlowPane cropsPane = new FlowPane(15, 15);
            for (String crop : data.suitableCrops) {
                Label cropLabel = new Label(crop);
                cropLabel.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white; -fx-padding: 10 20; -fx-background-radius: 20; -fx-font-size: 14px;");
                cropsPane.getChildren().add(cropLabel);
            }

            resultsBox.getChildren().addAll(seasonLabel, weatherBox, cropsLabel, cropsPane);
            resultsBox.setVisible(true);
        });

        content.getChildren().addAll(title, stateBox, resultsBox);
        ScrollPane scrollPane = new ScrollPane(content);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background: transparent;");

        root.setCenter(scrollPane);
        Scene scene = new Scene(root, 1200, 800);
        primaryStage.setScene(scene);
    }

    // -------------------------
    // PROFITABILITY CALCULATOR
    // -------------------------
    private void showProfitabilityCalculator() {
        if (!ensureSession()) { showLoginPage(); return; }

        BorderPane root = createMainLayout("Profitability Calculator");

        VBox content = new VBox(20);
        content.setPadding(new Insets(30));

        Label title = new Label("Calculate Crop Profitability");
        title.setStyle("-fx-font-size: 24px; -fx-font-weight: bold; -fx-text-fill: #333;");

        GridPane inputGrid = new GridPane();
        inputGrid.setHgap(15);
        inputGrid.setVgap(15);
        inputGrid.setPadding(new Insets(20));
        inputGrid.setStyle("-fx-background-color: white; -fx-background-radius: 10; -fx-padding: 30;");

        ComboBox<String> cropCombo = createComboBox("Select Crop", "Wheat", "Rice", "Cotton", "Sugarcane", "Maize", "Soybean");
        TextField areaField = createStyledTextField("Land Area (acres)");
        TextField seedCost = createStyledTextField("Seed Cost (₹)");
        TextField fertilizerCost = createStyledTextField("Fertilizer Cost (₹)");
        TextField laborCost = createStyledTextField("Labor Cost (₹)");
        TextField otherCost = createStyledTextField("Other Costs (₹)");
        TextField expectedYield = createStyledTextField("Expected Yield (quintals)");
        TextField marketPrice = createStyledTextField("Market Price (₹/quintal)");

        inputGrid.add(new Label("Crop:"), 0, 0);
        inputGrid.add(cropCombo, 1, 0);
        inputGrid.add(new Label("Land Area:"), 0, 1);
        inputGrid.add(areaField, 1, 1);
        inputGrid.add(new Label("Seed Cost:"), 0, 2);
        inputGrid.add(seedCost, 1, 2);
        inputGrid.add(new Label("Fertilizer Cost:"), 0, 3);
        inputGrid.add(fertilizerCost, 1, 3);
        inputGrid.add(new Label("Labor Cost:"), 0, 4);
        inputGrid.add(laborCost, 1, 4);
        inputGrid.add(new Label("Other Costs:"), 0, 5);
        inputGrid.add(otherCost, 1, 5);
        inputGrid.add(new Label("Expected Yield:"), 0, 6);
        inputGrid.add(expectedYield, 1, 6);
        inputGrid.add(new Label("Market Price:"), 0, 7);
        inputGrid.add(marketPrice, 1, 7);

        Button calculateBtn = createStyledButton("Calculate Profitability", "#FF9800");
        VBox resultsBox = new VBox(20);
        resultsBox.setVisible(false);

        calculateBtn.setOnAction(e -> {
            double seed = parseDoubleOrZero(seedCost.getText());
            double fert = parseDoubleOrZero(fertilizerCost.getText());
            double labor = parseDoubleOrZero(laborCost.getText());
            double other = parseDoubleOrZero(otherCost.getText());
            double yield = parseDoubleOrZero(expectedYield.getText());
            double price = parseDoubleOrZero(marketPrice.getText());

            if (yield <= 0 || price <= 0) {
                showAlert("Input Error", "Please enter valid expected yield and market price (> 0).");
                return;
            }

            double totalCost = seed + fert + labor + other;
            double totalRevenue = yield * price;
            double profit = totalRevenue - totalCost;

            resultsBox.getChildren().clear();

            HBox summaryBox = new HBox(20);
            summaryBox.setAlignment(Pos.CENTER);
            summaryBox.getChildren().addAll(
                createStatCard("Total Cost", "₹" + String.format("%.0f", totalCost), "#F44336"),
                createStatCard("Total Revenue", "₹" + String.format("%.0f", totalRevenue), "#2196F3"),
                createStatCard("Net Profit", "₹" + String.format("%.0f", profit), profit >= 0 ? "#4CAF50" : "#F44336")
            );

            PieChart costChart = createCostBreakdownChart(seed, fert, labor, other);
            BarChart<String, Number> marginChart = createProfitMarginChart(totalCost, totalRevenue, profit);

            HBox chartsBox = new HBox(20);
            chartsBox.getChildren().addAll(costChart, marginChart);
            HBox.setHgrow(costChart, Priority.ALWAYS);
            HBox.setHgrow(marginChart, Priority.ALWAYS);

            resultsBox.getChildren().addAll(summaryBox, chartsBox);
            resultsBox.setVisible(true);
        });

        content.getChildren().addAll(title, inputGrid, calculateBtn, resultsBox);
        ScrollPane scrollPane = new ScrollPane(content);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background: transparent;");

        root.setCenter(scrollPane);
        Scene scene = new Scene(root, 1200, 800);
        primaryStage.setScene(scene);
    }

    // -------------------------
    // Helpers & UI components (unchanged logic)
    // -------------------------
    private BorderPane createMainLayout(String pageName) {
        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #F5F5F5;");

        HBox navbar = new HBox(20);
        navbar.setPadding(new Insets(15, 30, 15, 30));
        navbar.setAlignment(Pos.CENTER_LEFT);
        navbar.setStyle("-fx-background-color: white; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.1), 5, 0, 0, 2);");

        Button backBtn = createSmallButton("← Back", "#666");
        backBtn.setOnAction(e -> showDashboard());

        Label pageLabel = new Label(pageName);
        pageLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: #333;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        String username = currentUser != null ? currentUser.getUsername() : "";
        Label userLabel = new Label(username);
        userLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #666;");

        navbar.getChildren().addAll(backBtn, pageLabel, spacer, userLabel);
        root.setTop(navbar);

        return root;
    }

    private Button createStyledButton(String text, String color) {
        Button btn = new Button(text);
        btn.setPrefWidth(200);
        btn.setStyle(String.format("-fx-background-color: %s; -fx-text-fill: white; -fx-font-size: 14px; -fx-padding: 12 24; -fx-background-radius: 8; -fx-cursor: hand; -fx-font-weight: bold;", color));
        btn.setOnMouseEntered(e -> {
            btn.setScaleX(1.03); btn.setScaleY(1.03);
            btn.setStyle(String.format("-fx-background-color: derive(%s, -10%%); -fx-text-fill: white; -fx-font-size: 14px; -fx-padding: 12 24; -fx-background-radius: 8; -fx-cursor: hand; -fx-font-weight: bold;", color));
        });
        btn.setOnMouseExited(e -> {
            btn.setScaleX(1.0); btn.setScaleY(1.0);
            btn.setStyle(String.format("-fx-background-color: %s; -fx-text-fill: white; -fx-font-size: 14px; -fx-padding: 12 24; -fx-background-radius: 8; -fx-cursor: hand; -fx-font-weight: bold;", color));
        });
        return btn;
    }

    private Button createSmallButton(String text, String color) {
        Button btn = new Button(text);
        btn.setStyle(String.format("-fx-background-color: %s; -fx-text-fill: white; -fx-font-size: 12px; -fx-padding: 8 16; -fx-background-radius: 6; -fx-cursor: hand;", color));
        return btn;
    }

    private Button createMenuButton(String text) {
        Button btn = new Button(text);
        btn.setPrefWidth(220);
        btn.setAlignment(Pos.CENTER_LEFT);
        btn.setStyle("-fx-background-color: transparent; -fx-text-fill: #666; -fx-font-size: 14px; -fx-padding: 15 20; -fx-background-radius: 8; -fx-cursor: hand;");
        btn.setOnMouseEntered(e -> btn.setStyle("-fx-background-color: #E8F5E9; -fx-text-fill: #2E7D32; -fx-font-size: 14px; -fx-padding: 15 20; -fx-background-radius: 8; -fx-font-weight: bold;"));
        btn.setOnMouseExited(e -> btn.setStyle("-fx-background-color: transparent; -fx-text-fill: #666; -fx-font-size: 14px; -fx-padding: 15 20; -fx-background-radius: 8;"));
        return btn;
    }

    private TextField createStyledTextField(String prompt) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.setStyle("-fx-font-size: 14px; -fx-padding: 10; -fx-background-radius: 6; -fx-border-color: #E0E0E0; -fx-border-radius: 6;");
        return field;
    }

    private ComboBox<String> createComboBox(String prompt, String... items) {
        ComboBox<String> combo = new ComboBox<>();
        combo.setPromptText(prompt);
        combo.getItems().addAll(items);
        combo.setStyle("-fx-font-size: 14px; -fx-background-radius: 6;");
        combo.setPrefWidth(200);
        return combo;
    }

    private VBox createStatCard(String label, String value, String color) {
        VBox card = new VBox(10);
        card.setAlignment(Pos.CENTER);
        card.setPadding(new Insets(25));
        card.setPrefWidth(200);
        card.setStyle(String.format("-fx-background-color: white; -fx-background-radius: 12; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.1), 10, 0, 0, 3); -fx-border-color: %s; -fx-border-width: 0 0 4 0;", color));
        Label valueLabel = new Label(value);
        valueLabel.setStyle(String.format("-fx-font-size: 28px; -fx-font-weight: bold; -fx-text-fill: %s;", color));
        Label labelText = new Label(label);
        labelText.setStyle("-fx-font-size: 14px; -fx-text-fill: #666;");
        card.getChildren().addAll(valueLabel, labelText);
        return card;
    }

    private VBox createWeatherCard(String icon, String label, String value) {
        VBox card = new VBox(5);
        card.setAlignment(Pos.CENTER);
        Label iconLabel = new Label(icon);
        iconLabel.setStyle("-fx-font-size: 36px;");
        Label valueLabel = new Label(value);
        valueLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: #1976D2;");
        Label labelText = new Label(label);
        labelText.setStyle("-fx-font-size: 12px; -fx-text-fill: #666;");
        card.getChildren().addAll(iconLabel, valueLabel, labelText);
        return card;
    }

    private HBox createCropCard(CropRecommendation rec) {
        HBox card = new HBox(15);
        card.setPadding(new Insets(15));
        card.setStyle("-fx-background-color: #E8F5E9; -fx-background-radius: 8;");
        VBox info = new VBox(5);
        Label cropName = new Label(rec.cropName);
        cropName.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #2E7D32;");
        Label suitability = new Label("Suitability: " + rec.suitability + "%");
        Label profit = new Label("Expected Profit: ₹" + rec.profitMargin);
        info.getChildren().addAll(cropName, suitability, profit);
        card.getChildren().add(info);
        return card;
    }

    private LineChart<String, Number> createSeasonalTrendChart() {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        xAxis.setLabel("Month");
        yAxis.setLabel("Productivity Index");
        LineChart<String, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setTitle("Seasonal Productivity Trends");
        chart.setStyle("-fx-background-color: white; -fx-background-radius: 10;");
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Productivity");
        series.getData().addAll(
            new XYChart.Data<>("Jan", 65), new XYChart.Data<>("Feb", 70), new XYChart.Data<>("Mar", 75),
            new XYChart.Data<>("Apr", 80), new XYChart.Data<>("May", 85), new XYChart.Data<>("Jun", 90),
            new XYChart.Data<>("Jul", 88), new XYChart.Data<>("Aug", 85), new XYChart.Data<>("Sep", 78),
            new XYChart.Data<>("Oct", 72), new XYChart.Data<>("Nov", 68), new XYChart.Data<>("Dec", 65)
        );
        chart.getData().add(series);
        return chart;
    }

    private PieChart createCropDistributionChart() {
        PieChart chart = new PieChart();
        chart.setTitle("Crop Distribution");
        chart.setStyle("-fx-background-color: white; -fx-background-radius: 10;");
        chart.getData().addAll(
            new PieChart.Data("Wheat", 30),
            new PieChart.Data("Rice", 25),
            new PieChart.Data("Cotton", 20),
            new PieChart.Data("Sugarcane", 15),
            new PieChart.Data("Others", 10)
        );
        return chart;
    }

    private BarChart<String, Number> createProfitabilityChart(List<CropRecommendation> recommendations) {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        xAxis.setLabel("Crop");
        yAxis.setLabel("Profit Margin (₹)");
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setTitle("Expected Profitability by Crop");
        chart.setStyle("-fx-background-color: white; -fx-background-radius: 10;");
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Profit Margin");
        for (CropRecommendation rec : recommendations) series.getData().add(new XYChart.Data<>(rec.cropName, rec.profitMargin));
        chart.getData().add(series);
        return chart;
    }

    private PieChart createCostBreakdownChart(double seed, double fert, double labor, double other) {
        PieChart chart = new PieChart();
        chart.setTitle("Cost Breakdown");
        chart.setStyle("-fx-background-color: white; -fx-background-radius: 10;");
        chart.getData().addAll(
            new PieChart.Data("Seeds", Math.max(0, seed)),
            new PieChart.Data("Fertilizers", Math.max(0, fert)),
            new PieChart.Data("Labor", Math.max(0, labor)),
            new PieChart.Data("Other", Math.max(0, other))
        );
        return chart;
    }

    private BarChart<String, Number> createProfitMarginChart(double cost, double revenue, double profit) {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        xAxis.setLabel("Category");
        yAxis.setLabel("Amount (₹)");
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setTitle("Financial Summary");
        chart.setStyle("-fx-background-color: white; -fx-background-radius: 10;");
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Amount");
        series.getData().add(new XYChart.Data<>("Cost", cost));
        series.getData().add(new XYChart.Data<>("Revenue", revenue));
        series.getData().add(new XYChart.Data<>("Profit", profit));
        chart.getData().add(series);
        return chart;
    }

    // -------------------------
    // Business logic (unchanged)
    // -------------------------
    private List<CropRecommendation> predictCrops(String soil, String season, String rainfall, String temp, String state) {
        List<CropRecommendation> recommendations = new ArrayList<>();
        if ("Kharif".equalsIgnoreCase(season)) {
            recommendations.add(new CropRecommendation("Rice", 85, 45000));
            recommendations.add(new CropRecommendation("Cotton", 78, 52000));
            recommendations.add(new CropRecommendation("Maize", 82, 38000));
            recommendations.add(new CropRecommendation("Soybean", 75, 42000));
        } else if ("Rabi".equalsIgnoreCase(season)) {
            recommendations.add(new CropRecommendation("Wheat", 90, 48000));
            recommendations.add(new CropRecommendation("Barley", 80, 35000));
            recommendations.add(new CropRecommendation("Mustard", 76, 40000));
            recommendations.add(new CropRecommendation("Chickpea", 82, 43000));
        } else {
            recommendations.add(new CropRecommendation("Watermelon", 85, 55000));
            recommendations.add(new CropRecommendation("Cucumber", 78, 38000));
            recommendations.add(new CropRecommendation("Muskmelon", 80, 45000));
        }
        return recommendations;
    }

    private SeasonalData detectSeason(String state) {
        int month = LocalDate.now().getMonthValue();
        String season;
        List<String> crops;
        if (month >= 6 && month <= 10) {
            season = "Kharif (Monsoon Season)";
            crops = Arrays.asList("Rice", "Cotton", "Maize", "Soybean", "Groundnut", "Bajra");
        } else if (month >= 11 || month <= 3) {
            season = "Rabi (Winter Season)";
            crops = Arrays.asList("Wheat", "Barley", "Mustard", "Chickpea", "Peas", "Lentil");
        } else {
            season = "Zaid (Summer Season)";
            crops = Arrays.asList("Watermelon", "Cucumber", "Muskmelon", "Bitter Gourd", "Pumpkin");
        }
        int temperature = 20 + (int) (Math.random() * 15);
        int humidity = 50 + (int) (Math.random() * 30);
        int rainfall = 50 + (int) (Math.random() * 200);
        return new SeasonalData(season, temperature, humidity, rainfall, crops);
    }

    // -------------------------
    // Persistence & utilities
    // -------------------------
    private void savePredictionResults(List<CropRecommendation> recommendations) {
        if (currentUser == null || recommendations == null || recommendations.isEmpty()) return;
        Task<Void> saveTask = new Task<>() {
            @Override protected Void call() {
                try {
                    // Create batch data list
                    List<CropData> batch = new ArrayList<>();
                    String detectedSeason = "detected_season"; // placeholder: keep logic consistent
                    String detectedSoil = "detected_soil";
                    for (CropRecommendation rec : recommendations) {
                        batch.add(new CropData(currentUser.getId(), rec.cropName, detectedSeason, detectedSoil, 1.0, rec.profitMargin));
                    }
                    dbManager.saveMultipleCropData(batch);
                } catch (Exception ex) {
                    logger.log(Level.WARNING, "Failed to persist predictions", ex);
                }
                return null;
            }
        };
        new Thread(saveTask).start();
    }

    // Recursively clear chart data to avoid leaking series references.
    private void cleanupChartResources(Pane container) {
        if (container == null) return;
        for (Node node : new ArrayList<>(container.getChildren())) {
            if (node instanceof Chart) {
                Chart c = (Chart) node;
                if (c instanceof XYChart) {
                    ((XYChart<?, ?>) c).getData().clear();
                } else if (c instanceof PieChart) {
                    ((PieChart) c).getData().clear();
                }
            } else if (node instanceof Pane) {
                cleanupChartResources((Pane) node);
            }
        }
        container.getChildren().clear();
    }

    private boolean ensureSession() {
        if (sessionManager == null || !sessionManager.isValid()) {
            showAlert("Session", "Please login again.");
            return false;
        }
        sessionManager.renewSession();
        return true;
    }

    private String sanitizeInput(String input) {
        if (input == null) return null;
        return input.trim().replaceAll("[<>\"'`]", "");
    }

    private double parseDoubleOrZero(String s) {
        if (isNullOrEmpty(s)) return 0.0;
        try {
            double v = Double.parseDouble(s.trim());
            return v >= 0 ? v : 0.0;
        } catch (NumberFormatException ex) {
            return 0.0;
        }
    }

    private boolean isNullOrEmpty(String s) { return s == null || s.trim().isEmpty(); }

    private void showSignupDialog() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Sign Up");
        dialog.setHeaderText("Create New Account");

        GridPane grid = new GridPane();
        grid.setHgap(10); grid.setVgap(10); grid.setPadding(new Insets(20));

        TextField usernameField = new TextField(); usernameField.setPromptText("Username");
        PasswordField passwordField = new PasswordField(); passwordField.setPromptText("Password");
        TextField emailField = new TextField(); emailField.setPromptText("Email");
        ComboBox<String> stateCombo = createComboBox("Select State", "Maharashtra", "Punjab", "Uttar Pradesh", "Tamil Nadu", "Karnataka");

        grid.add(new Label("Username:"), 0, 0); grid.add(usernameField, 1, 0);
        grid.add(new Label("Password:"), 0, 1); grid.add(passwordField, 1, 1);
        grid.add(new Label("Email:"), 0, 2); grid.add(emailField, 1, 2);
        grid.add(new Label("State:"), 0, 3); grid.add(stateCombo, 1, 3);

        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        dialog.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                String username = sanitizeInput(usernameField.getText());
                String password = passwordField.getText();
                String email = sanitizeInput(emailField.getText());
                String state = stateCombo.getValue();

                String validation = validateNewUser(username, password, email);
                if (validation != null) {
                    showAlert("Input Error", validation);
                    return;
                }

                Task<Boolean> createTask = new Task<>() {
                    @Override protected Boolean call() { return dbManager.createUser(username, password, email, state); }
                };

                createTask.setOnSucceeded(ev -> {
                    if (Boolean.TRUE.equals(createTask.getValue())) showAlert("Success", "Account created successfully! Please login.");
                    else showAlert("Error", "Failed to create account. Username may already exist.");
                });

                createTask.setOnFailed(ev -> {
                    logger.log(Level.SEVERE, "User creation failed", createTask.getException());
                    showAlert("Error", "Failed to create account. See logs.");
                });

                new Thread(createTask).start();
            }
        });
    }

    private String validateNewUser(String username, String password, String email) {
        if (isNullOrEmpty(username) || username.length() < Config.MIN_USERNAME_LENGTH) return "Username must be at least " + Config.MIN_USERNAME_LENGTH + " characters.";
        if (isNullOrEmpty(password) || password.length() < Config.MIN_PASSWORD_LENGTH) return "Password must be at least " + Config.MIN_PASSWORD_LENGTH + " characters.";
        if (!isNullOrEmpty(email) && !Pattern.matches(Config.EMAIL_REGEX, email)) return "Invalid email format.";
        return null;
    }

    private void showAlert(String title, String content) {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle(title);
            alert.setHeaderText(null);
            alert.setContentText(content);
            alert.showAndWait();
        });
    }

    private void animateTransition(Runnable action) {
        if (primaryStage == null || primaryStage.getScene() == null || primaryStage.getScene().getRoot() == null) {
            action.run(); return;
        }
        FadeTransition fadeOut = new FadeTransition(Duration.millis(300), primaryStage.getScene().getRoot());
        fadeOut.setFromValue(1); fadeOut.setToValue(0);
        fadeOut.setOnFinished(e -> {
            action.run();
            if (primaryStage.getScene() == null || primaryStage.getScene().getRoot() == null) return;
            FadeTransition fadeIn = new FadeTransition(Duration.millis(300), primaryStage.getScene().getRoot());
            fadeIn.setFromValue(0); fadeIn.setToValue(1); fadeIn.play();
        });
        fadeOut.play();
    }

    public static void main(String[] args) { launch(args); }

    // -------------------------
    // Inner / helper classes
    // -------------------------

    // DatabaseManager using HikariCP pooling (single-file-friendly)
    static final class DatabaseManager {
        private static final HikariDataSource dataSource;

        static {
            HikariConfig cfg = new HikariConfig();
            cfg.setJdbcUrl(Config.DB_URL);
            cfg.setMaximumPoolSize(10);
            cfg.setPoolName("AgrisaarthiPool");
            cfg.addDataSourceProperty("journal_mode", "WAL"); // SQLite performance tweak
            dataSource = new HikariDataSource(cfg);
        }

        public DatabaseManager() {
            createTablesIfNeeded();
        }

        private Connection connect() throws SQLException { return dataSource.getConnection(); }

        public void close() { try { dataSource.close(); } catch (Exception e) { logger.log(Level.WARNING, "Failed closing pool", e); } }

        private void createTablesIfNeeded() {
            String createVersion = "CREATE TABLE IF NOT EXISTS db_version (version INTEGER)";
            String createUsers = "CREATE TABLE IF NOT EXISTS users (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "username TEXT UNIQUE NOT NULL," +
                "password_hash TEXT NOT NULL," +
                "email TEXT," +
                "state TEXT," +
                "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)";
            String createCrops = "CREATE TABLE IF NOT EXISTS crops (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "user_id INTEGER," +
                "crop_name TEXT," +
                "season TEXT," +
                "soil_type TEXT," +
                "area REAL," +
                "profit REAL," +
                "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
                "FOREIGN KEY(user_id) REFERENCES users(id))";

            try (Connection conn = connect();
                 Statement stmt = conn.createStatement()) {

                stmt.execute(createVersion);

                int currentVersion = 0;
                try (ResultSet rs = stmt.executeQuery("SELECT version FROM db_version LIMIT 1")) {
                    if (rs.next()) currentVersion = rs.getInt("version");
                } catch (SQLException ignore) { /* no version yet */ }

                if (currentVersion < 1) {
                    stmt.execute(createUsers);
                    stmt.execute(createCrops);
                    try (PreparedStatement del = conn.prepareStatement("DELETE FROM db_version")) { del.executeUpdate(); } catch (SQLException ignore) {}
                    try (PreparedStatement ins = conn.prepareStatement("INSERT INTO db_version (version) VALUES (?)")) {
                        ins.setInt(1, 1); ins.executeUpdate();
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "DB init error", e);
            }
        }

        public boolean createUser(String username, String password, String email, String state) {
            String checkSql = "SELECT 1 FROM users WHERE username = ?";
            String insertSql = "INSERT INTO users (username, password_hash, email, state) VALUES (?, ?, ?, ?)";
            try (Connection conn = connect();
                 PreparedStatement check = conn.prepareStatement(checkSql)) {

                check.setString(1, username);
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) return false;
                }

                String hashed = BCrypt.hashpw(password, BCrypt.gensalt());
                try (PreparedStatement ins = conn.prepareStatement(insertSql)) {
                    ins.setString(1, username);
                    ins.setString(2, hashed);
                    ins.setString(3, email);
                    ins.setString(4, state);
                    ins.executeUpdate();
                    return true;
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "createUser error", e);
                return false;
            }
        }

        public boolean authenticateUser(String username, String password) {
            String sql = "SELECT password_hash FROM users WHERE username = ?";
            try (Connection conn = connect();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String stored = rs.getString("password_hash");
                        return stored != null && BCrypt.checkpw(password, stored);
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "authenticateUser error", e);
            }
            return false;
        }

        public User getUser(String username) {
            String sql = "SELECT id, username, email, state FROM users WHERE username = ?";
            try (Connection conn = connect();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return new User(rs.getInt("id"), rs.getString("username"), rs.getString("email"), rs.getString("state"));
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "getUser error", e);
            }
            return null;
        }

        public void saveCropData(int userId, String cropName, String season, String soilType, double area, double profit) {
            String sql = "INSERT INTO crops (user_id, crop_name, season, soil_type, area, profit) VALUES (?, ?, ?, ?, ?, ?)";
            try (Connection conn = connect();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, userId); ps.setString(2, cropName); ps.setString(3, season);
                ps.setString(4, soilType); ps.setDouble(5, area); ps.setDouble(6, profit);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "saveCropData error", e);
            }
        }

        // Batch insert optimized for multiple records
        public void saveMultipleCropData(List<CropData> cropDataList) {
            if (cropDataList == null || cropDataList.isEmpty()) return;
            String sql = "INSERT INTO crops (user_id, crop_name, season, soil_type, area, profit) VALUES (?, ?, ?, ?, ?, ?)";
            try (Connection conn = connect();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                conn.setAutoCommit(false);
                for (CropData data : cropDataList) {
                    ps.setInt(1, data.userId);
                    ps.setString(2, data.cropName);
                    ps.setString(3, data.season);
                    ps.setString(4, data.soilType);
                    ps.setDouble(5, data.area);
                    ps.setDouble(6, data.profit);
                    ps.addBatch();
                }
                ps.executeBatch();
                conn.commit();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Batch insert error", e);
            }
        }
    }

    // -------------------------
    // Config
    // -------------------------
    static final class Config {
        public static final String DB_URL = "jdbc:sqlite:agrisaarthi.db";
        public static final int MIN_PASSWORD_LENGTH = 6;
        public static final int MIN_USERNAME_LENGTH = 3;
        public static final String EMAIL_REGEX = "^[A-Za-z0-9+_.-]+@(.+)$";

        public static final int MAX_LOGIN_ATTEMPTS = 5;
        public static final long LOCKOUT_DURATION_MS = 15 * 60 * 1000L; // 15 min
        public static final long SESSION_TIMEOUT_MS = 30 * 60 * 1000L; // 30 min
        public static final boolean DEBUG_MODE = false;
    }

    // -------------------------
    // Session Manager
    // -------------------------
    static final class SessionManager {
        private volatile long lastActivity;
        private final User user;
        private final long durationMs = Config.SESSION_TIMEOUT_MS;

        public SessionManager(User user) { this.user = user; renewSession(); }

        public void renewSession() { this.lastActivity = System.currentTimeMillis(); }

        public boolean isValid() { return (System.currentTimeMillis() - lastActivity) < durationMs; }

        public void logout() { /* any cleanup if needed */ }
    }

    // -------------------------
    // LoginAttemptManager (rate limiting)
    // -------------------------
    static final class LoginAttemptManager {
        private static final Map<String, LoginAttempt> attempts = new HashMap<>();

        public static synchronized boolean isLockedOut(String username) {
            LoginAttempt a = attempts.get(username);
            if (a == null) return false;
            if (System.currentTimeMillis() - a.lastAttempt > Config.LOCKOUT_DURATION_MS) {
                attempts.remove(username); return false;
            }
            return a.attempts >= Config.MAX_LOGIN_ATTEMPTS;
        }

        public static synchronized void recordAttempt(String username, boolean success) {
            if (username == null) return;
            LoginAttempt a = attempts.getOrDefault(username, new LoginAttempt());
            if (success) { attempts.remove(username); return; }
            a.attempts++;
            a.lastAttempt = System.currentTimeMillis();
            attempts.put(username, a);
        }

        private static final class LoginAttempt { int attempts = 0; long lastAttempt = 0; }
    }

    // -------------------------
    // DataCache
    // -------------------------
    static final class DataCache {
        private static final Map<String, CachedEntry> cropCache = new HashMap<>();
        private static final long CACHE_DURATION = 15 * 60 * 1000L; // 15 min

        public static synchronized void cacheCropData(String key, List<CropRecommendation> data) {
            cropCache.put(key, new CachedEntry(data, System.currentTimeMillis()));
        }

        public static synchronized List<CropRecommendation> getCachedCropData(String key) {
            CachedEntry e = cropCache.get(key);
            if (e == null) return null;
            if (System.currentTimeMillis() - e.stamp > CACHE_DURATION) { cropCache.remove(key); return null; }
            return e.data;
        }

        private static final class CachedEntry {
            final List<CropRecommendation> data; final long stamp;
            CachedEntry(List<CropRecommendation> d, long s) { data = d; stamp = s; }
        }
    }

    // -------------------------
    // Domain / small DTOs
    // -------------------------
    static final class CropData {
        final int userId; final String cropName; final String season; final String soilType; final double area; final double profit;
        CropData(int userId, String cropName, String season, String soilType, double area, double profit) {
            this.userId = userId; this.cropName = cropName; this.season = season; this.soilType = soilType; this.area = area; this.profit = profit;
        }
    }

    static final class User {
        private final int id; private final String username; private final String email; private final String state;
        public User(int id, String username, String email, String state) { this.id = id; this.username = username; this.email = email; this.state = state; }
        public int getId() { return id; } public String getUsername() { return username; } public String getEmail() { return email; } public String getState() { return state; }
    }

    static final class CropRecommendation { String cropName; int suitability; int profitMargin; public CropRecommendation(String c, int s, int p) { cropName = c; suitability = s; profitMargin = p; } }

    static final class SeasonalData { String season; int temperature; int humidity; int rainfall; List<String> suitableCrops; SeasonalData(String s, int t, int h, int r, List<String> c) { season = s; temperature = t; humidity = h; rainfall = r; suitableCrops = c; } }
}