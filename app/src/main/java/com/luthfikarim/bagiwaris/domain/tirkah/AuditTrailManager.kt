package com.luthfikarim.bagiwaris.domain.tirkah

/**
 * Append-only audit trail helper ensuring historical records are never deleted or overwritten.
 */
object AuditTrailManager {

    fun append(
        tirkahCase: TirkahCase,
        actor: String,
        actionType: AuditActionType,
        entityId: String,
        beforeData: String,
        afterData: String,
        reason: String
    ): TirkahCase {
        val entry = AuditLogEntry(
            actor = actor.ifBlank { "Pengguna" },
            actionType = actionType,
            entityId = entityId,
            beforeData = beforeData,
            afterData = afterData,
            reason = reason.ifBlank { actionType.label }
        )
        return tirkahCase.copy(auditLogs = tirkahCase.auditLogs + entry)
    }
}
