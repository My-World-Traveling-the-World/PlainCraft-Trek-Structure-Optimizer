package local.plaincraft.trekoptimizer;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public record TrekOptimizationConfig(boolean enabled, int validationSampleRate, int logInterval) {
    private static final boolean DEFAULT_ENABLED = true;
    private static final int DEFAULT_VALIDATION_SAMPLE_RATE = 8;
    private static final int DEFAULT_LOG_INTERVAL = 4_096;

    public static TrekOptimizationConfig load(Path path) {
        Properties properties = new Properties();
        if (Files.isRegularFile(path)) {
            try (Reader reader = Files.newBufferedReader(path)) {
                properties.load(reader);
            } catch (IOException exception) {
                PlainCraftTrekStructureOptimizer.LOGGER.warn(
                        "[PlainCraft Trek Optimizer] Failed to read {}; defaults will be used.", path, exception);
            }
        }

        boolean enabled = Boolean.parseBoolean(properties.getProperty("enabled", Boolean.toString(DEFAULT_ENABLED)));
        int validationSampleRate = parseInt(
                properties,
                "validationSampleRate",
                DEFAULT_VALIDATION_SAMPLE_RATE,
                0,
                1_000_000);
        int logInterval = parseInt(properties, "logInterval", DEFAULT_LOG_INTERVAL, 128, 1_000_000);
        TrekOptimizationConfig config = new TrekOptimizationConfig(enabled, validationSampleRate, logInterval);
        writeNormalized(path, config);
        return config;
    }

    private static int parseInt(Properties properties, String key, int fallback, int minimum, int maximum) {
        String raw = properties.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            return Math.clamp(Integer.parseInt(raw.trim()), minimum, maximum);
        } catch (NumberFormatException exception) {
            PlainCraftTrekStructureOptimizer.LOGGER.warn(
                    "[PlainCraft Trek Optimizer] Invalid {}={}; using {}.", key, raw, fallback);
            return fallback;
        }
    }

    private static void writeNormalized(Path path, TrekOptimizationConfig config) {
        Properties normalized = new Properties();
        normalized.setProperty("enabled", Boolean.toString(config.enabled()));
        normalized.setProperty("validationSampleRate", Integer.toString(config.validationSampleRate()));
        normalized.setProperty("logInterval", Integer.toString(config.logInterval()));
        try {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path)) {
                normalized.store(
                        writer,
                        "validationSampleRate=1 keeps every predicted-empty start for validation; "
                                + "8 is the first-test grey mode; 256 is release mode; 0 disables pass-through samples.");
            }
        } catch (IOException exception) {
            PlainCraftTrekStructureOptimizer.LOGGER.warn(
                    "[PlainCraft Trek Optimizer] Failed to write normalized config {}.", path, exception);
        }
    }
}
