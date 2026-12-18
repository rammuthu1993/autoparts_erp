package com.autoparts.erp.ai.model;

import java.util.Set;

public record AiUser(String subject, Set<String> authorities) {
    public boolean hasRole(String role) {
        return role != null && authorities.contains(role);
    }
}
