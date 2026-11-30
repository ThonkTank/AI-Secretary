package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy;
import de.thonktank.autosecretary.domain.model.FlowResourceState;
import de.thonktank.autosecretary.domain.model.FlowRunResourceSnapshot;
import de.thonktank.autosecretary.domain.model.FlowRunStepSnapshot;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.RestTimerPolicy;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.StepAmountKind;
import de.thonktank.autosecretary.domain.model.StepPrescription;
import de.thonktank.autosecretary.domain.model.StepFlowRun;
import de.thonktank.autosecretary.domain.model.StepFlowRunState;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.LocalDate;

final class StepFlowEntityMapper {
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

    StepFlowRun toDomain(StepFlowRunEntity value) {
        return new StepFlowRun(value.id, TaskId.of(value.taskId), value.seedStepId,
                value.sourceKey, LocalDate.parse(value.scheduledOn),
                TaskSlot.fromStorage(value.slot), StepFlowRunState.valueOf(value.state),
                value.currentPosition, value.readyAtEpochMillis, value.currentExecutionOccurrenceId,
                value.queueOrder, value.nextExecutionSequence, value.createdAtEpochMillis,
                value.updatedAtEpochMillis);
    }

    StepFlowRunEntity toEntity(StepFlowRun value) {
        return new StepFlowRunEntity(value.id, value.taskId.value, value.seedStepId,
                value.sourceKey, value.scheduledOn.toString(), value.slot.storageCode,
                value.state.name(), value.currentPosition, value.readyAtEpochMillis,
                value.currentExecutionOccurrenceId, value.queueOrder, value.nextExecutionSequence,
                value.createdAtEpochMillis, value.updatedAtEpochMillis);
    }

    FlowRunStepSnapshot toDomain(FlowRunStepEntity value) {
        FlowDelayPolicy delay = value.delayMode == null ? null : new FlowDelayPolicy(
                FlowDelayPolicy.Mode.valueOf(value.delayMode), value.defaultDelayMillis,
                value.lastUsedDelayMillis);
        return FlowRunStepSnapshot.rehydrate(value.id, value.runId, value.position,
                value.sourceTemplateId, value.text, new StepPrescription(
                amount(value.amountKind, value.plannedSets,
                value.plannedReps, value.plannedDurationSeconds),
                RestTimerPolicy.fromStorage(value.restTimerMode, value.restTimerSeconds)), LegacyTrainingNote.append(value.note,
                        value.plannedLoadMode, value.plannedLoadUnit, value.plannedLoadMilli), delay,
                value.chosenDelayMillis);
    }

    FlowRunStepEntity toEntity(FlowRunStepSnapshot value) {
        StoredAmount amount = stored(value.prescription.amount);
        return new FlowRunStepEntity(value.id, value.runId, value.position,
                value.sourceTemplateId, value.text, amount.kind.storageCode(), amount.sets,
                amount.repetitions, amount.durationSeconds,
                value.prescription.rest.mode.name(),
                value.prescription.rest.customSeconds, "UNSPECIFIED",
                "NONE", null, 2,
                value.note,
                value.delayAfter == null ? null : value.delayAfter.mode.name(),
                value.delayAfter == null ? null : value.delayAfter.defaultDelayMillis,
                value.delayAfter == null ? null : value.delayAfter.lastUsedDelayMillis,
                value.chosenDelayMillis);
    }

    FlowRunResourceSnapshot toDomain(FlowRunResourceEntity value) {
        return new FlowRunResourceSnapshot(value.id, value.runId, value.sourceLeaseId,
                value.resourceId, value.resourceName, value.capacityAtCreation, value.units,
                value.acquirePosition, value.releasePosition,
                FlowResourceState.valueOf(value.state), value.reservedAtEpochMillis,
                value.activatedAtEpochMillis, value.releasedAtEpochMillis);
    }

    FlowRunResourceEntity toEntity(FlowRunResourceSnapshot value) {
        return new FlowRunResourceEntity(value.id, value.runId, value.sourceLeaseId,
                value.resourceId, value.resourceName, value.capacityAtCreation, value.units,
                value.acquirePosition, value.releasePosition, value.state.name(),
                value.reservedAtEpochMillis, value.activatedAtEpochMillis,
                value.releasedAtEpochMillis);
    }

    private static StepAmount amount(String kind, Integer sets, Integer repetitions,
                                     Integer durationSeconds) {
        return StepAmount.fromStorage(StepAmountKind.fromStorage(kind), sets, repetitions,
                durationSeconds);
    }

    private static StoredAmount stored(StepAmount amount) {
        if (amount instanceof StepAmount.SetsReps) {
            StepAmount.SetsReps value = (StepAmount.SetsReps) amount;
            return new StoredAmount(amount.kind(), value.sets, value.repetitions, null);
        }
        if (amount instanceof StepAmount.Repetitions)
            return new StoredAmount(amount.kind(), null,
                    ((StepAmount.Repetitions) amount).repetitions, null);
        if (amount instanceof StepAmount.Duration)
            return new StoredAmount(amount.kind(), null, null,
                    ((StepAmount.Duration) amount).seconds);
        return new StoredAmount(StepAmountKind.NONE, null, null, null);
    }

    private static final class StoredAmount {
        final StepAmountKind kind;
        final Integer sets;
        final Integer repetitions;
        final Integer durationSeconds;

        StoredAmount(StepAmountKind kind, Integer sets, Integer repetitions,
                     Integer durationSeconds) {
            this.kind = kind;
            this.sets = sets;
            this.repetitions = repetitions;
            this.durationSeconds = durationSeconds;
        }
    }
}
