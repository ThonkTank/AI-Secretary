package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.LocalDate;

final class FlowEntityMapper {
    FlowCandidate toDomain(FlowCandidateEntity value) {
        return new FlowCandidate(value.id, TaskId.of(value.taskId), value.seedStepId,
                value.sourceKey, LocalDate.parse(value.scheduledOn),
                TaskSlot.fromStorage(value.slot), value.queueOrder, value.createdAtEpochMillis);
    }

    FlowCandidateEntity toEntity(FlowCandidate value) {
        return new FlowCandidateEntity(value.id, value.taskId.value, value.seedStepId,
                value.sourceKey, value.scheduledOn.toString(), value.slot.storageCode,
                value.queueOrder, value.createdAtEpochMillis);
    }

    FlowTaskSheetPlacement toDomain(FlowTaskSheetPlacementEntity value) {
        return new FlowTaskSheetPlacement(value.id, TaskId.of(value.taskId),
                TaskSlot.fromStorage(value.slot), LocalDate.parse(value.displayOn),
                value.sortOrder);
    }

    FlowTaskSheetPlacementEntity toEntity(FlowTaskSheetPlacement value) {
        return new FlowTaskSheetPlacementEntity(value.id, value.taskId.value,
                value.slot.storageCode, value.displayOn.toString(), value.sortOrder);
    }

    CapacityResource toDomain(CapacityResourceEntity value) {
        return new CapacityResource(value.id, value.name, value.capacity);
    }

    CapacityResourceEntity toEntity(CapacityResource value) {
        return new CapacityResourceEntity(value.id, value.name, value.normalizedName,
                value.capacity);
    }
}
