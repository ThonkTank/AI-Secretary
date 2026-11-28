package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.TaskWriteReceipts;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayList;
import java.util.List;

public final class RoomTaskWriteReceipts implements TaskWriteReceipts {
    private final CatalogDao dao;

    public RoomTaskWriteReceipts(CatalogDao dao) { this.dao = dao; }

    @Override public List<TaskId> find(Scope scope, String requestId) {
        String stored = dao.createdTaskIds(scope.name(), requestId);
        if (stored == null) return null;
        try {
            JSONArray values = new JSONArray(stored);
            List<TaskId> result = new ArrayList<>(values.length());
            for (int i = 0; i < values.length(); i++) result.add(TaskId.of(values.getString(i)));
            return result;
        } catch (JSONException e) {
            throw new IllegalStateException("Invalid task write receipt", e);
        }
    }

    @Override public void record(Scope scope, String requestId, List<TaskId> created) {
        JSONArray values = new JSONArray();
        for (TaskId id : created) values.put(id.value);
        dao.insertReceipt(new TaskWriteReceiptEntity(scope.name(), requestId, values.toString()));
    }
}
