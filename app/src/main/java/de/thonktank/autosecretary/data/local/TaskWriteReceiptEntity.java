package de.thonktank.autosecretary.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;

@Entity(tableName = "task_write_receipts", primaryKeys = {"scope", "requestId"})
public final class TaskWriteReceiptEntity {
    @NonNull public final String scope;
    @NonNull public final String requestId;
    @NonNull public final String createdIds;

    public TaskWriteReceiptEntity(@NonNull String scope, @NonNull String requestId, @NonNull String createdIds) {
        this.scope = scope;
        this.requestId = requestId;
        this.createdIds = createdIds;
    }
}
