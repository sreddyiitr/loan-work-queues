package com.loanqueues.orchestrator.config;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Checks the X-User header before it is stored as created_by or updated_by. */
public final class UserHeader {

    private UserHeader() {}

    public static void check(String user) {
        if (user.isBlank() || user.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-User must have 1 to 100 characters");
        }
    }
}
