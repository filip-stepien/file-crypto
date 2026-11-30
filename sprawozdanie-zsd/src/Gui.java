import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Region;
import javafx.scene.transform.Transform;
import javafx.stage.Stage;
import javafx.stage.Window;
import xyz.cursedman.filecrypto.App;
import xyz.cursedman.filecrypto.benchmark.BenchmarkCsvExporter;
import xyz.cursedman.filecrypto.benchmark.BenchmarkResult;
import xyz.cursedman.filecrypto.benchmark.TestFileSizes;
import xyz.cursedman.filecrypto.controllers.DecryptionSettingsController;
import xyz.cursedman.filecrypto.controllers.EncryptionSettingsController;
import xyz.cursedman.filecrypto.controllers.FileTableController;
import xyz.cursedman.filecrypto.cryptors.CryptorAlgorithm;
import xyz.cursedman.filecrypto.keys.AsymmetricKeyCreator;
import xyz.cursedman.filecrypto.keys.KeyInputField;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class Gui {

    private static final Path GEN = Path.of("gen").toAbsolutePath();
    private static final Path ENCRYPTED = GEN.resolve("encrypted");
    private static final Path DECRYPTED = GEN.resolve("decrypted");
    private static final List<Path> FILES_TO_ENCRYPT = List.of(Path.of("../README.md"), Path.of("../pom.xml"), Path.of("../flake.nix"));
    private static final String ARCHIVE_NAME = "archive";
    private static final CryptorAlgorithm SYMMETRIC_ALGORITHM = CryptorAlgorithm.AES_GCM;
    private static final CryptorAlgorithm ASYMMETRIC_ALGORITHM = CryptorAlgorithm.RSA_OAEP_AES_GCM;
    private static final int SYMMETRIC_KEY_BYTES = 32;
    private static final String BENCHMARK_SIZES_MB = "1, 5, 10";
    private static final int BENCHMARK_REPETITIONS = 3;
    private static final double SCALE = 2;
    private static final double WINDOW_WIDTH = 1200;
    private static final double DECRYPT_HEIGHT = 380;
    private static final Duration SETTLE = Duration.ofMillis(700);
    private static final Duration TIMEOUT = Duration.ofMinutes(30);
    private static final int MEGABYTE = 1024 * 1024;

    private static Stage stage;
    private static List<Object> controllers;

    public static void main(String[] args) throws Exception {
        deleteRecursively(ENCRYPTED);
        deleteRecursively(DECRYPTED);
        Files.createDirectories(ENCRYPTED);
        Files.createDirectories(DECRYPTED);

        CountDownLatch started = new CountDownLatch(1);
        Platform.startup(started::countDown);
        started.await();
        stage = onFx(() -> {
            Stage window = new Stage();
            new App().start(window);
            return window;
        });

        loadUi();
        Node encryptUi = onFx(() -> stage.getScene().getRoot());
        String privateKey = encrypt();
        waitFor(() -> stage.getScene().getRoot() != encryptUi);
        loadUi();
        decrypt(privateKey);
        List<BenchmarkResult> results = benchmark();

        BenchmarkCsvExporter.export(GEN.resolve("benchmark.csv"), results);
        Files.write(GEN.resolve("gui.csv"), List.of(
            "symmetric_algorithm,asymmetric_algorithm,files_to_encrypt,benchmark_sizes_mb,benchmark_repetitions,jvm_version,cpu,processors,max_heap_mb",
            Stream.of(
                SYMMETRIC_ALGORITHM.getName(),
                ASYMMETRIC_ALGORITHM.getName(),
                FILES_TO_ENCRYPT.stream().map(path -> path.getFileName().toString()).collect(Collectors.joining(", ")),
                BENCHMARK_SIZES_MB,
                String.valueOf(BENCHMARK_REPETITIONS),
                System.getProperty("java.version"),
                cpuModel(),
                String.valueOf(Runtime.getRuntime().availableProcessors()),
                String.valueOf(Runtime.getRuntime().maxMemory() / MEGABYTE)
            ).map(Gui::csvValue).collect(Collectors.joining(","))
        ));

        Platform.exit();
    }

    private static String encrypt() throws Exception {
        Node tab = selectTab(0);
        FileTableController files = controller(FileTableController.class, 0);
        EncryptionSettingsController settings = controller(EncryptionSettingsController.class, 0);
        Node keySettings = tab.lookup("#settingsContainer");

        onFx(() -> {
            files.addFiles(FILES_TO_ENCRYPT.stream().map(path -> path.toAbsolutePath().normalize().toFile()).toList());
            settings.getPathInputController().setPath(ENCRYPTED);
            ((TextField) tab.lookup("#fileName")).setText(ARCHIVE_NAME);
            selectAlgorithm(tab, SYMMETRIC_ALGORITHM);
            textFields(keySettings).getFirst().setText(HexFormat.of().formatHex(randomBytes(SYMMETRIC_KEY_BYTES)));
            return null;
        });
        screenshot(stage.getScene().getRoot(), "encrypt-symmetric", WINDOW_WIDTH);

        onFx(() -> {
            selectAlgorithm(tab, ASYMMETRIC_ALGORITHM);
            button(keySettings, "Generate").fire();
            return null;
        });
        screenshot(stage.getScene().getRoot(), "encrypt-asymmetric", WINDOW_WIDTH);

        String privateKey = onFx(() -> textFields(keySettings).stream()
            .filter(field -> !field.isEditable())
            .findFirst()
            .orElseThrow()
            .getText());
        click(tab, "#button");
        screenshotDialog("encrypt-success");

        return privateKey;
    }

    private static void decrypt(String privateKey) throws Exception {
        Node tab = selectTab(1);
        DecryptionSettingsController settings = controller(DecryptionSettingsController.class, 0);

        onFx(() -> {
            settings.getInputFilePathController().setPath(ENCRYPTED.resolve(ARCHIVE_NAME + ".enc"));
            settings.getOutputFilePathController().setPath(DECRYPTED);
            settings.getKeyInput().setText(privateKey);
            return null;
        });
        screenshot(stage.getScene().getRoot(), "decrypt", WINDOW_WIDTH, DECRYPT_HEIGHT);
        click(tab, "#button");
        screenshotDialog("decrypt-success");

        onFx(() -> {
            settings.getKeyInput().setText(otherPrivateKey());
            return null;
        });
        click(tab, "#button");
        screenshotDialog("decrypt-error");
    }

    @SuppressWarnings("unchecked")
    private static List<BenchmarkResult> benchmark() throws Exception {
        Node tab = selectTab(2);
        FileTableController files = controller(FileTableController.class, 1);
        TableView<BenchmarkResult> table = (TableView<BenchmarkResult>) tab.lookup("#resultsTable");
        int fileCount = TestFileSizes.parse(BENCHMARK_SIZES_MB).size();
        int measurementCount = fileCount * CryptorAlgorithm.values().length;

        onFx(() -> {
            ((TextField) tab.lookup("#testFileSizesField")).setText(BENCHMARK_SIZES_MB);
            ((Spinner<Integer>) tab.lookup("#repetitionsSpinner")).getValueFactory().setValue(BENCHMARK_REPETITIONS);
            button(tab, "Generate test files").fire();
            return null;
        });
        waitFor(() -> files.getFiles().size() == fileCount);

        click(tab, "#button");
        waitFor(() -> table.getItems().size() == measurementCount);
        screenshot(stage.getScene().getRoot(), "benchmark-results", WINDOW_WIDTH);

        TabPane resultTabs = (TabPane) tab.lookup("#resultsTabPane");
        for (Tab resultTab : resultTabs.getTabs().subList(1, resultTabs.getTabs().size())) {
            onFx(() -> {
                resultTabs.getSelectionModel().select(resultTab);
                return null;
            });
            screenshot(resultTab.getContent(), "chart-" + resultTab.getText().toLowerCase().replace(' ', '-'));
        }

        return onFx(() -> List.copyOf(table.getItems()));
    }

    private static void loadUi() throws Exception {
        List<Object> created = new ArrayList<>();
        onFx(() -> {
            FXMLLoader loader = new FXMLLoader(App.class.getResource("views/app.fxml"));
            loader.setControllerFactory(type -> {
                try {
                    Object controller = type.getDeclaredConstructor().newInstance();
                    created.add(controller);
                    return controller;
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            });
            stage.getScene().setRoot(loader.load());
            return null;
        });
        controllers = created;
    }

    private static Node selectTab(int index) throws Exception {
        return onFx(() -> {
            TabPane tabs = (TabPane) stage.getScene().getRoot();
            tabs.getSelectionModel().select(index);
            return tabs.getTabs().get(index).getContent();
        });
    }

    private static <T> T controller(Class<T> type, int index) {
        return controllers.stream().filter(type::isInstance).map(type::cast).toList().get(index);
    }

    @SuppressWarnings("unchecked")
    private static void selectAlgorithm(Node tab, CryptorAlgorithm algorithm) {
        ((ComboBox<String>) tab.lookup("#algorithmComboBox")).getSelectionModel().select(algorithm.getName());
    }

    private static List<TextField> textFields(Node container) {
        return container.lookupAll(".text-field").stream()
            .filter(TextField.class::isInstance)
            .map(TextField.class::cast)
            .toList();
    }

    private static Button button(Node container, String text) {
        return container.lookupAll(".button").stream()
            .filter(node -> node instanceof Button button && button.getText().equals(text))
            .map(Button.class::cast)
            .findFirst()
            .orElseThrow();
    }

    private static void click(Node tab, String selector) throws Exception {
        onFx(() -> {
            ((Button) tab.lookup(selector)).fire();
            return null;
        });
    }

    private static void screenshotDialog(String name) throws Exception {
        DialogPane dialog = waitFor(() -> Window.getWindows().stream()
            .filter(Window::isShowing)
            .map(Window::getScene)
            .filter(scene -> scene != null && scene.getRoot() instanceof DialogPane)
            .map(scene -> (DialogPane) scene.getRoot())
            .findFirst()
            .orElse(null));
        screenshot(dialog, name);
        onFx(() -> {
            ((Button) dialog.lookupButton(ButtonType.OK)).fire();
            return null;
        });
    }

    private static void screenshot(Node node, String name) throws Exception {
        screenshot(node, name, -1);
    }

    private static void screenshot(Node node, String name, double width) throws Exception {
        screenshot(node, name, width, -1);
    }

    private static void screenshot(Node node, String name, double width, double height) throws Exception {
        Thread.sleep(SETTLE);
        WritableImage image = onFx(() -> {
            if (node instanceof Region region) {
                region.applyCss();
                region.layout();
                double layoutWidth = width > 0 ? width : region.prefWidth(-1);
                region.resize(layoutWidth, height > 0 ? height : region.prefHeight(layoutWidth));
                region.layout();
            }
            SnapshotParameters parameters = new SnapshotParameters();
            parameters.setTransform(Transform.scale(SCALE, SCALE));
            return node.snapshot(parameters, null);
        });

        int imageWidth = (int) image.getWidth();
        int imageHeight = (int) image.getHeight();
        int[] pixels = new int[imageWidth * imageHeight];
        image.getPixelReader().getPixels(0, 0, imageWidth, imageHeight, PixelFormat.getIntArgbInstance(), pixels, 0, imageWidth);
        BufferedImage bufferedImage = new BufferedImage(imageWidth, imageHeight, BufferedImage.TYPE_INT_ARGB);
        bufferedImage.setRGB(0, 0, imageWidth, imageHeight, pixels, 0, imageWidth);
        ImageIO.write(bufferedImage, "png", GEN.resolve(name + ".png").toFile());
    }

    private static <T> T waitFor(Callable<T> condition) throws Exception {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            T value = onFx(condition);
            if (value != null && !Boolean.FALSE.equals(value)) {
                return value;
            }
            Thread.sleep(SETTLE);
        }
        throw new IllegalStateException("Timed out waiting for the application");
    }

    private static <T> T onFx(Callable<T> action) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(action.call());
            } catch (Exception e) {
                result.completeExceptionally(e);
            }
        });
        return result.get();
    }

    private static String otherPrivateKey() {
        AsymmetricKeyCreator keyCreator = (AsymmetricKeyCreator) CryptorAlgorithm.getKeyCreator(ASYMMETRIC_ALGORITHM);
        Map<String, String> defaults = keyCreator.getKeyGeneratorFields().stream()
            .collect(Collectors.toMap(KeyInputField::getId, KeyInputField::getDefaultValue));
        return keyCreator.toDecryptionKeyInput(keyCreator.generateCryptorKey(defaults));
    }

    private static byte[] randomBytes(int size) {
        byte[] bytes = new byte[size];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    private static void deleteRecursively(Path directory) throws IOException {
        if (Files.exists(directory)) {
            try (Stream<Path> paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    private static String cpuModel() throws IOException {
        try (Stream<String> lines = Files.lines(Path.of("/proc/cpuinfo"))) {
            return lines.filter(line -> line.startsWith("model name"))
                .map(line -> line.substring(line.indexOf(':') + 1).trim())
                .findFirst()
                .orElse("");
        }
    }

    private static String csvValue(String value) {
        return value.contains(",") || value.contains("\"") ? "\"" + value.replace("\"", "\"\"") + "\"" : value;
    }
}
