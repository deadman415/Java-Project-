package org.moviesystem.dao;

import org.moviesystem.model.User;

import java.security.SecureRandom;
import java.sql.*;

public class UserDAO {
    public static User authenticateUser(String username, String password) {
        String sql = "SELECT * FROM accounts WHERE username = ?";
        try (Connection conn = DatabaseUtil.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, username);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    int id = rs.getInt("aid");
                    String stored = rs.getString("password");
                    String type = rs.getString("atype");

                    boolean ok;
                    if (PasswordHasher.isHashed(stored)) {
                        ok = PasswordHasher.verify(password, stored);
                    } else {
                        // Legacy plaintext row: accept once, then upgrade to a hash.
                        ok = stored != null && stored.equals(password);
                        if (ok) {
                            upgradeToHash(conn, id, password);
                        }
                    }
                    if (ok) {
                        return new User(id, rs.getString("username"), null, type);
                    }
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    private static void upgradeToHash(Connection conn, int id, String password) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement("UPDATE accounts SET password = ? WHERE aid = ?")) {
            stmt.setString(1, PasswordHasher.hash(password));
            stmt.setInt(2, id);
            stmt.executeUpdate();
        }
    }

    public static void initializeUsersTable() {
        String createTableSQL =
            "CREATE TABLE IF NOT EXISTS accounts (" +
            "aid INT AUTO_INCREMENT PRIMARY KEY, " +
            "username VARCHAR(50) NOT NULL UNIQUE, " +
            "password VARCHAR(255) NOT NULL, " +
            "atype VARCHAR(10) NOT NULL)";

        try (Connection conn = DatabaseUtil.getConnection();
             Statement stmt = conn.createStatement()) {

            stmt.executeUpdate(createTableSQL);
            // Tables created by older versions had VARCHAR(50), too short for a hash.
            stmt.executeUpdate("ALTER TABLE accounts MODIFY password VARCHAR(255) NOT NULL");

            seedAccount(conn, "admin", "MOVIES_ADMIN_PASSWORD", "admin");
            seedAccount(conn, "user", "MOVIES_USER_PASSWORD", "user");

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private static void seedAccount(Connection conn, String username, String envVar, String type) throws SQLException {
        try (PreparedStatement check = conn.prepareStatement("SELECT 1 FROM accounts WHERE username = ?")) {
            check.setString(1, username);
            try (ResultSet rs = check.executeQuery()) {
                if (rs.next()) {
                    return;
                }
            }
        }

        String password = System.getenv(envVar);
        boolean generated = password == null || password.isEmpty();
        if (generated) {
            password = randomPassword();
        }

        try (PreparedStatement insert = conn.prepareStatement(
                "INSERT INTO accounts (username, password, atype) VALUES (?, ?, ?)")) {
            insert.setString(1, username);
            insert.setString(2, PasswordHasher.hash(password));
            insert.setString(3, type);
            insert.executeUpdate();
        }

        if (generated) {
            System.out.println("Created '" + username + "' account with generated password: " + password
                    + "  (shown once; set " + envVar + " to choose your own before first run)");
        }
    }

    private static String randomPassword() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return sb.toString();
    }
}
