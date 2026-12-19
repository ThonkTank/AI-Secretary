package de.thonktank.autosecretary.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import de.thonktank.autosecretary.domain.model.RewardBooking;

@Entity(tableName = "reward_bookings",
        foreignKeys = {
                @ForeignKey(entity = OccurrenceEntity.class, parentColumns = "id",
                        childColumns = "effectiveOccurrenceId", onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = OccurrenceStepEntity.class, parentColumns = "id",
                        childColumns = "occurrenceStepId", onDelete = ForeignKey.CASCADE)
        },
        indices = {@Index("transactionId"), @Index("effectiveOccurrenceId"),
                @Index("occurrenceStepId"), @Index("ownerId"),
                @Index(value = "reversesBookingId", unique = true)})
public final class RewardBookingEntity {
    @PrimaryKey @NonNull public final String id;
    @NonNull public final String transactionId;
    /** Original booking location, intentionally without an occurrence FK. */
    @NonNull public final String occurrenceId;
    @NonNull public final String effectiveOccurrenceId;
    @Nullable public final String occurrenceStepId;
    @NonNull public final String ownerId;
    @NonNull public final String kind;
    @NonNull public final String target;
    public final int xpDelta;
    public final int comboPointDelta;
    @NonNull public final String bookedOn;
    @Nullable public final String reversesBookingId;
    @Nullable public final Integer plannedXp;

    public static RewardBookingEntity fromDomain(RewardBooking value) {
        return new RewardBookingEntity(value.id, value.transactionId,
                value.originOccurrenceId, value.effectiveOccurrenceId, value.occurrenceStepId, value.ownerId,
                value.kind.name(), value.target.name(), value.xpDelta, value.comboPointDelta,
                value.bookedOn.toString(), value.reversesBookingId, value.plannedXp);
    }

    public RewardBookingEntity(@NonNull String id, @NonNull String transactionId,
                               @NonNull String occurrenceId, @NonNull String effectiveOccurrenceId,
                               @Nullable String occurrenceStepId,
                               @NonNull String ownerId, @NonNull String kind,
                               @NonNull String target, int xpDelta, int comboPointDelta,
                               @NonNull String bookedOn, @Nullable String reversesBookingId,
                               @Nullable Integer plannedXp) {
        this.id = id; this.transactionId = transactionId; this.occurrenceId = occurrenceId;
        this.effectiveOccurrenceId = effectiveOccurrenceId;
        this.occurrenceStepId = occurrenceStepId; this.ownerId = ownerId; this.kind = kind;
        this.target = target; this.xpDelta = xpDelta; this.comboPointDelta = comboPointDelta;
        this.bookedOn = bookedOn; this.reversesBookingId = reversesBookingId;
        this.plannedXp = plannedXp;
    }
}
