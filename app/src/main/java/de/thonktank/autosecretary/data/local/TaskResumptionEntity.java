package de.thonktank.autosecretary.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;

@Entity(tableName = "task_resumptions", primaryKeys = {"kind", "ownerId", "stepId"})
public class TaskResumptionEntity {
    @NonNull public String kind;
    @NonNull public String ownerId;
    @NonNull public String stepId;
    @NonNull public String resumeOn;

    public TaskResumptionEntity(@NonNull String kind, @NonNull String ownerId, @NonNull String stepId, @NonNull String resumeOn) {
        this.kind = kind;
        this.ownerId = ownerId;
        this.stepId = stepId;
        this.resumeOn = resumeOn;
    }
}
