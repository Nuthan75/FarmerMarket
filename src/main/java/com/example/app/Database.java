package com.example.app;

import java.sql.*;
import java.util.*;

/** All SQL goes through here, always with ? parameters (prevents SQL injection). */
public class Database {
    private final Connection conn;

    public Database(String file) throws SQLException {
        conn = DriverManager.getConnection("jdbc:sqlite:" + file);
        run("PRAGMA foreign_keys = ON");
        run("""
            CREATE TABLE IF NOT EXISTS farmers(
              id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, village TEXT NOT NULL,
              phone TEXT UNIQUE NOT NULL, pin_hash TEXT NOT NULL)""");
        run("""
            CREATE TABLE IF NOT EXISTS produce(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              farmer_id INTEGER NOT NULL REFERENCES farmers(id) ON DELETE CASCADE,
              crop TEXT NOT NULL, price INTEGER NOT NULL, qty INTEGER NOT NULL,
              updated TEXT DEFAULT (date('now','localtime')), UNIQUE(farmer_id, crop))""");
        run("""
            CREATE TABLE IF NOT EXISTS price_history(
              farmer_id INTEGER NOT NULL REFERENCES farmers(id) ON DELETE CASCADE,
              crop TEXT NOT NULL, price INTEGER NOT NULL, day TEXT NOT NULL,
              UNIQUE(farmer_id, crop, day))""");
        run("""
            CREATE TABLE IF NOT EXISTS orders(
              id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT UNIQUE NOT NULL,
              farmer_id INTEGER NOT NULL REFERENCES farmers(id) ON DELETE CASCADE,
              crop TEXT NOT NULL, price INTEGER NOT NULL, qty INTEGER NOT NULL,
              buyer TEXT NOT NULL, buyer_phone TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'Pending',
              created TEXT DEFAULT (datetime('now','localtime')))""");
        run("""
            CREATE TABLE IF NOT EXISTS notices(
              id INTEGER PRIMARY KEY AUTOINCREMENT, message TEXT NOT NULL,
              day TEXT DEFAULT (date('now','localtime')))""");
        run("""
            CREATE TABLE IF NOT EXISTS calls(
              id INTEGER PRIMARY KEY AUTOINCREMENT, keys TEXT NOT NULL DEFAULT '',
              started TEXT DEFAULT (datetime('now','localtime')))""");
    }

    private PreparedStatement prepare(String sql, Object... args) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
        return ps;
    }

    /** INSERT, UPDATE, DELETE. Returns the number of rows changed. */
    public int run(String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = prepare(sql, args)) {
            ps.execute();
            return Math.max(ps.getUpdateCount(), 0);
        }
    }

    public List<Map<String, Object>> rows(String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = prepare(sql, args); ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData m = rs.getMetaData();
            List<Map<String, Object>> out = new ArrayList<>();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= m.getColumnCount(); i++) row.put(m.getColumnLabel(i), rs.getObject(i));
                out.add(row);
            }
            return out;
        }
    }

    /** First row, or null. */
    public Map<String, Object> row(String sql, Object... args) throws SQLException {
        List<Map<String, Object>> r = rows(sql, args);
        return r.isEmpty() ? null : r.get(0);
    }

    /** Runs several changes as one unit: all succeed or none do. */
    public void transaction(SqlWork work) throws Exception {
        conn.setAutoCommit(false);
        try {
            work.run();
            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    public interface SqlWork { void run() throws Exception; }
}
