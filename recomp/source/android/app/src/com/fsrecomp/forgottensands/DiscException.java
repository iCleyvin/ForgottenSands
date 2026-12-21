package com.fsrecomp.forgottensands;

import java.io.IOException;

/**
 * What is wrong with the player's copy of the game (a disc image, a ZIP or a folder), with the exact file it is about.
 * The app turns it into a message in the player's language (SetupActivity.messageFor). Plain Java (tested on the PC too).
 */
public final class DiscException extends IOException {
    public enum Problem {
        /** Not an Xbox 360 disc image, nor a ZIP. */
        NOT_A_DISC,
        /** 7z or RAR: the app reads ZIP only. */
        COMPRESSED,
        /** The image ends too soon. Detail: the file of the disc that ends past it, if one does. */
        TRUNCATED,
        /** Its folder tables make no sense. */
        DAMAGED,
        /** Another game, or another release of this one. */
        OTHER_GAME,
        /** A file the game needs is not in the copy. Detail: its path. */
        MISSING_FILE,
        /** A file the game needs has another size: cut short, or changed. Detail: "path: found bytes, expected bytes". */
        WRONG_SIZE,
        /** A ZIP without its end (the list of what is in it): cut short, or one part of a split ZIP. */
        ZIP_INCOMPLETE,
        /** A ZIP packed with a method the app cannot unpack. Detail: the method's name or number. */
        ZIP_METHOD,
        /** A ZIP with a password. */
        ZIP_ENCRYPTED,
        /** The packed data of a file in the ZIP is damaged. Detail: that file. */
        ZIP_DAMAGED,
        /** A ZIP with neither a disc image nor the files of the disc in it. */
        ZIP_NOTHING,
        /** A folder without the files of the disc (no default.xex in it or in its folders). */
        FOLDER_NOTHING,
        /** A file of the copy could not be read. Detail: "path: why". */
        READ_FAILED,
        /** A file could not be written into the phone. Detail: "path: why". */
        WRITE_FAILED,
        /** A file could not be copied from the disc image into the phone (reading or writing). Detail: "path: why". */
        COPY_FAILED,
    }

    public final Problem problem;
    /** The file it is about, or "" (never null). */
    public final String detail;

    public DiscException(Problem problem) { this(problem, ""); }

    public DiscException(Problem problem, String detail) {
        super(detail == null || detail.isEmpty() ? problem.name() : problem.name() + ": " + detail);
        this.problem = problem;
        this.detail = detail == null ? "" : detail;
    }

    /** "path: why", for READ_FAILED and WRITE_FAILED: why in the words of the system, which the log keeps too. */
    static String about(String path, Throwable why) {
        String message = why.getMessage();
        return path + ": " + (message == null || message.isEmpty() ? why.getClass().getSimpleName() : message);
    }
}
