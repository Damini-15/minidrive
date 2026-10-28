package com.example.minidrive.entity;

/** Access a user has on a file. Each level includes the ones below it. */
public enum Permission {
    VIEW(1),
    DOWNLOAD(2),
    RESHARE(3),
    OWNER(4);

    private final int level;

    Permission(int level) {
        this.level = level;
    }

    public boolean atLeast(Permission other) {
        return level >= other.level;
    }
}
