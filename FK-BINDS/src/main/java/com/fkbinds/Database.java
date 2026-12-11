package com.fkbinds;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;

public class Database {
    private final String url;
    public Database() throws Exception {
        Files.createDirectories(Path.of("data"));
        url = "jdbc:sqlite:data/fkbinds.db";
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.executeUpdate("CREATE TABLE IF NOT EXISTS bound_groups(guild_id TEXT NOT NULL, group_id TEXT NOT NULL, group_name TEXT, PRIMARY KEY(guild_id,group_id))");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS bindings(guild_id TEXT NOT NULL, group_id TEXT NOT NULL, rank_id INTEGER NOT NULL, rank_name TEXT NOT NULL, discord_role_id TEXT NOT NULL, PRIMARY KEY(guild_id,group_id,rank_id))");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS verified(discord_id TEXT PRIMARY KEY, roblox_id TEXT NOT NULL, username TEXT NOT NULL)");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS pending(discord_id TEXT PRIMARY KEY, roblox_id TEXT NOT NULL, username TEXT NOT NULL, code TEXT NOT NULL, expires_at INTEGER NOT NULL)");
        }
    }
    private Connection connect() throws SQLException { return DriverManager.getConnection(url); }

    public synchronized void saveGroup(String guild, String group, String name, List<RobloxApi.GroupRole> roles, Map<Long,String> matched) throws SQLException {
        try (Connection c=connect()) {
            c.setAutoCommit(false);
            try (PreparedStatement p=c.prepareStatement("INSERT OR REPLACE INTO bound_groups VALUES(?,?,?)")) {
                p.setString(1,guild); p.setString(2,group); p.setString(3,name); p.executeUpdate();
            }
            try (PreparedStatement p=c.prepareStatement("DELETE FROM bindings WHERE guild_id=? AND group_id=?")) {
                p.setString(1,guild); p.setString(2,group); p.executeUpdate();
            }
            try (PreparedStatement p=c.prepareStatement("INSERT INTO bindings VALUES(?,?,?,?,?)")) {
                for (RobloxApi.GroupRole r: roles) {
                    String roleId=matched.get(r.id());
                    if (roleId==null) continue;
                    p.setString(1,guild); p.setString(2,group); p.setLong(3,r.id()); p.setString(4,r.name()); p.setString(5,roleId); p.addBatch();
                }
                p.executeBatch();
            }
            c.commit();
        }
    }
    public synchronized List<GroupBinding> groups(String guild) throws SQLException {
        List<GroupBinding> out=new ArrayList<>();
        try (Connection c=connect(); PreparedStatement p=c.prepareStatement("SELECT group_id,group_name FROM bound_groups WHERE guild_id=?")) {
            p.setString(1,guild);
            try(ResultSet r=p.executeQuery()){ while(r.next()) out.add(new GroupBinding(r.getString(1),r.getString(2))); }
        }
        return out;
    }
    public synchronized List<RankBinding> bindings(String guild, String group) throws SQLException {
        List<RankBinding> out=new ArrayList<>();
        try(Connection c=connect(); PreparedStatement p=c.prepareStatement("SELECT rank_id,rank_name,discord_role_id FROM bindings WHERE guild_id=? AND group_id=?")) {
            p.setString(1,guild); p.setString(2,group);
            try(ResultSet r=p.executeQuery()){while(r.next()) out.add(new RankBinding(r.getLong(1),r.getString(2),r.getString(3)));}
        }
        return out;
    }
    public synchronized void unbind(String guild,String group) throws SQLException {
        try(Connection c=connect()) {
            for(String table: List.of("bindings","bound_groups")) try(PreparedStatement p=c.prepareStatement("DELETE FROM "+table+" WHERE guild_id=? AND group_id=?")) {
                p.setString(1,guild); p.setString(2,group); p.executeUpdate();
            }
        }
    }
    public synchronized void savePending(String discord,String roblox,String username,String code,long expiry) throws SQLException {
        try(Connection c=connect(); PreparedStatement p=c.prepareStatement("INSERT OR REPLACE INTO pending VALUES(?,?,?,?,?)")) {
            p.setString(1,discord);p.setString(2,roblox);p.setString(3,username);p.setString(4,code);p.setLong(5,expiry);p.executeUpdate();
        }
    }
    public synchronized Pending pending(String discord) throws SQLException {
        try(Connection c=connect();PreparedStatement p=c.prepareStatement("SELECT roblox_id,username,code,expires_at FROM pending WHERE discord_id=?")) {
            p.setString(1,discord);try(ResultSet r=p.executeQuery()){return r.next()?new Pending(r.getString(1),r.getString(2),r.getString(3),r.getLong(4)):null;}
        }
    }
    public synchronized void finishVerify(String discord,String roblox,String username) throws SQLException {
        try(Connection c=connect()) {
            try(PreparedStatement p=c.prepareStatement("INSERT OR REPLACE INTO verified VALUES(?,?,?)")){p.setString(1,discord);p.setString(2,roblox);p.setString(3,username);p.executeUpdate();}
            try(PreparedStatement p=c.prepareStatement("DELETE FROM pending WHERE discord_id=?")){p.setString(1,discord);p.executeUpdate();}
        }
    }
    public synchronized Verified verified(String discord) throws SQLException {
        try(Connection c=connect();PreparedStatement p=c.prepareStatement("SELECT roblox_id,username FROM verified WHERE discord_id=?")) {
            p.setString(1,discord);try(ResultSet r=p.executeQuery()){return r.next()?new Verified(r.getString(1),r.getString(2)):null;}
        }
    }
    public synchronized List<VerifiedMember> allVerified() throws SQLException {
        List<VerifiedMember> out=new ArrayList<>();
        try(Connection c=connect();Statement s=c.createStatement();ResultSet r=s.executeQuery("SELECT discord_id,roblox_id,username FROM verified")) {
            while(r.next()) out.add(new VerifiedMember(r.getString(1),r.getString(2),r.getString(3)));
        }
        return out;
    }
    public record GroupBinding(String id,String name) {}
    public record RankBinding(long rankId,String rankName,String discordRoleId) {}
    public record Pending(String robloxId,String username,String code,long expiresAt) {}
    public record Verified(String robloxId,String username) {}
    public record VerifiedMember(String discordId,String robloxId,String username) {}
}
