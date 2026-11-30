package com.autoparts.erp.ai.intelligence;

/**
 * High-level routing category for an incoming assistant request.
 *
 * <p>This classification is advisory only. It must never be used as an
 * authorization decision.</p>
 */
public enum IntentKind {
    GENERAL,
    ERP_DATA,
    KNOWLEDGE,
    CLARIFICATION
}
