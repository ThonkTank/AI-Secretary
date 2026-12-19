package de.thonktank.autosecretary.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.LocalDate;

@Entity(tableName = "combo_obligations",
        foreignKeys = {
                @ForeignKey(entity = TaskEntity.class, parentColumns = "id",
                        childColumns = "taskId", onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = OccurrenceEntity.class, parentColumns = "id",
                        childColumns = "occurrenceId", onDelete = ForeignKey.CASCADE)
        },
        indices = {
                @Index("taskId"), @Index("occurrenceId"),
                @Index(value = {"state", "ownerId", "slot", "occurrenceId", "resolvedOn"})
        })
public final class ComboObligationEntity {
    @PrimaryKey @NonNull public String id;
    @NonNull public String ownerId;
    @NonNull public String taskId;
    @NonNull public String kind;
    @NonNull public String slot;
    @NonNull public String scheduledOn;
    @NonNull public String occurrenceId;
    @NonNull public String state;
    @Nullable public String resolvedOn;

    public ComboObligationEntity(@NonNull String id, @NonNull String ownerId,
                                 @NonNull String taskId, @NonNull String kind,
                                 @NonNull String slot, @NonNull String scheduledOn,
                                 @NonNull String occurrenceId, @NonNull String state,
                                 @Nullable String resolvedOn) {
        this.id = id;
        this.ownerId = ownerId;
        this.taskId = taskId;
        this.kind = kind;
        this.slot = slot;
        this.scheduledOn = scheduledOn;
        this.occurrenceId = occurrenceId;
        this.state = state;
        this.resolvedOn = resolvedOn;
    }

    public static ComboObligationEntity fromDomain(ComboObligation value) {
        return new ComboObligationEntity(value.id, value.ownerId, value.taskId.value,
                value.kind.name(), value.slot.storageCode, value.scheduledOn.toString(),
                value.occurrenceId, value.state.name(),
                value.resolvedOn == null ? null : value.resolvedOn.toString());
    }

    public ComboObligation toDomain() {
        return new ComboObligation(id, ownerId, TaskId.of(taskId),
                ComboProgress.Kind.valueOf(kind), TaskSlot.fromStorage(slot),
                LocalDate.parse(scheduledOn), occurrenceId,
                ComboObligation.State.valueOf(state),
                resolvedOn == null ? null : LocalDate.parse(resolvedOn));
    }
}
