package org.example;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public class Config {
    private static final Properties PROPERTIES = new Properties();

    static {
        try (InputStream is = Config.class.getClassLoader().getResourceAsStream("application.properties")) {
            if (is != null) {
                PROPERTIES.load(is);
            } else {
                System.err.println("File application.properties non trovato!");
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // Legge stringhe
    public static String get(String chiave, String defaultValue) {
        return PROPERTIES.getProperty(chiave, defaultValue);
    }

    // Legge numeri interi
    public static int getInt(String chiave, int defaultValue) {
        String val = PROPERTIES.getProperty(chiave);
        try {
            return (val != null) ? Integer.parseInt(val.trim()) : defaultValue;
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}