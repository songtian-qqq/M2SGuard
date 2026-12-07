package com.m2sguard;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class GuardConfig {

    public static final Logger LOGGER = LoggerFactory.getLogger("M2SGuard");

    public static volatile boolean enabled = true;
    public static volatile boolean logStripped = true;

    static {
        load();
    }

    private GuardConfig() {
    }

    public static void load() {
        boolean enabledValue = true;
        boolean logValue = true;
        try {
            Path path = FabricLoader.getInstance().getConfigDir().resolve("m2sguard.properties");
            Properties properties = new Properties();
            if (Files.isRegularFile(path)) {
                try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    properties.load(reader);
                }
            } else {
                Files.createDirectories(path.getParent());
                String defaults = "# M2SGuard\n"
                        + "enabled=true\n"
                        + "log-stripped=true\n";
                Files.writeString(path, defaults, StandardCharsets.UTF_8);
            }
            enabledValue = Boolean.parseBoolean(properties.getProperty("enabled", "true").trim());
            logValue = Boolean.parseBoolean(properties.getProperty("log-stripped", "true").trim());
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("[M2SGuard] 配置读取失败，使用默认值", exception);
        }
        enabled = enabledValue;
        logStripped = logValue;
        LOGGER.info("[M2SGuard] 字体防护已{}", enabled ? "启用" : "关闭");
    }
}