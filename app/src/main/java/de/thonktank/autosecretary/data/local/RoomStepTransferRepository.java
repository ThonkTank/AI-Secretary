package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.StepTransferRepository;
import de.thonktank.autosecretary.domain.steps.OpenStepOrder;
import de.thonktank.autosecretary.domain.steps.TemplatePlacement;

import java.util.ArrayList;
import java.util.List;

public final class RoomStepTransferRepository implements StepTransferRepository {
    private final StepTransferDao dao;

    public RoomStepTransferRepository(AppDatabase database) {
        dao = database.stepTransfers();
    }

    @Override public TemplatePlacement placement(String id) {
        var row = dao.placement(id);
        return row == null ? null : placement(row);
    }

    @Override public List<TemplatePlacement> placements(TaskId source, TaskId target) {
        List<TemplatePlacement> result = new ArrayList<>();
        for (var row : dao.placements(source.value, target.value)) result.add(placement(row));
        return result;
    }

    private static TemplatePlacement placement(StepTransferDao.Placement row) {
        return new TemplatePlacement(row.id, TaskId.of(row.taskId), row.position, row.weekdayMask, row.intervalDays);
    }

    @Override public void placeTemplate(TemplatePlacement change) {
        if (dao.placeTemplate(change.id, change.taskId.value, change.position,
                change.weekdayMask, change.intervalDays) != 1)
            throw new IllegalStateException("Missing template during transfer");
    }

    @Override public List<OpenStepOrder> openStepOrders(TaskId source, TaskId target) {
        List<StepTransferDao.OrderRow> rows = dao.openStepOrders(source.value, target.value);
        List<OpenStepOrder> orders = new ArrayList<>();
        for (int i = 0; i < rows.size();) {
            StepTransferDao.OrderRow first = rows.get(i);
            List<OpenStepOrder.Entry> entries = new ArrayList<>();
            while (i < rows.size() && first.occurrenceId.equals(rows.get(i).occurrenceId)) {
                StepTransferDao.OrderRow row = rows.get(i++);
                if (row.stepId != null)
                    entries.add(new OpenStepOrder.Entry(row.stepId, row.sourceTemplateId, row.position, row.tieOrder));
            }
            orders.add(new OpenStepOrder(TaskId.of(first.taskId), TaskSlot.fromStorage(first.slot),
                    first.occurrenceId, entries));
        }
        return orders;
    }

    @Override public void relocateOccurrenceStep(String stepId, String occurrenceId, int position) {
        if (dao.relocateOccurrenceStep(stepId, occurrenceId, position) != 1)
            throw new IllegalStateException("Missing execution step during transfer");
    }
}
