package com.foodai.backend.datafoundation;

import java.net.URI;
import java.sql.Connection;
import java.sql.SQLException;

/** Runtime catalog access only. Import jobs use the stricter DataRepository.guard. */
public final class RuntimeDatabase {
    private RuntimeDatabase() {}

    public static String requireSchema(Connection connection) throws SQLException {
        String url = connection.getMetaData().getURL();
        if (url == null || !url.startsWith("jdbc:mysql://")) throw unavailable();
        URI endpoint = URI.create(url.substring(5));
        String host = endpoint.getHost();
        if (host == null || endpoint.getUserInfo() != null) throw unavailable();
        String schema;
        if ("127.0.0.1".equals(host) && endpoint.getPort() == 3306
                && "/foodai_staging".equals(endpoint.getRawPath())) {
            schema = "foodai_staging";
        } else if (host.endsWith(".aivencloud.com") && endpoint.getPort() > 0
                && "/defaultdb".equals(endpoint.getRawPath())) {
            schema = "defaultdb";
            // Check the negotiated session, not merely the requested JDBC options.
            try (var statement = connection.createStatement();
                 var rows = statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")) {
                if (!rows.next() || rows.getString(2) == null || rows.getString(2).isBlank()) throw unavailable();
            }
        } else {
            throw unavailable();
        }
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT DATABASE()")) {
            if (!rows.next() || !schema.equals(rows.getString(1))) throw unavailable();
        }
        return schema;
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException("FoodAI runtime database scope or TLS check failed");
    }
}
