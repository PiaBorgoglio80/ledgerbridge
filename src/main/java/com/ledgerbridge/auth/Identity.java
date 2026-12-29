package com.ledgerbridge.auth;

import java.util.UUID;

public record Identity(UUID id, UUID workspaceId, String role) {
    public void require(String expected) {
        if (!expected.equals(role)) throw com.ledgerbridge.web.ApiException.forbidden();
    }
}
