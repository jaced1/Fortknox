package com.fkbinds;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.requests.GatewayIntent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;

public class FKBinds {
    public static void main(String[] args) throws Exception {
        loadEnvFile();
        String token = System.getenv("DISCORD_TOKEN");
        if (token == null || token.isBlank()) token = System.getProperty("DISCORD_TOKEN");
        if (token == null || token.isBlank() || token.startsWith("PUT_")) {
            throw new IllegalStateException("Set DISCORD_TOKEN in your environment or .env file.");
        }
        Database db = new Database();
        RobloxApi roblox = new RobloxApi();
        BotListener listener = new BotListener(db, roblox);
        JDA jda = JDABuilder.createDefault(token)
                .enableIntents(EnumSet.of(GatewayIntent.GUILD_MEMBERS))
                .addEventListeners(listener)
                .build();
        jda.awaitReady();
        listener.registerCommands(jda);
        listener.startAutomaticSync(jda);
        System.out.println("FK BINDS is online as " + jda.getSelfUser().getName());
    }

    private static void loadEnvFile() {
        try {
            Path path = Path.of(".env");
            if (!Files.exists(path)) return;
            for (String line : Files.readAllLines(path)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) continue;
                String[] pair = trimmed.split("=", 2);
                if (System.getenv(pair[0].trim()) == null) {
                    System.setProperty(pair[0].trim(), pair[1].trim());
                    if (pair[0].trim().equals("DISCORD_TOKEN")) {
                        // Environment variables are immutable; Bot reads this system property fallback.
                    }
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Could not read .env", e);
        }
    }
}
