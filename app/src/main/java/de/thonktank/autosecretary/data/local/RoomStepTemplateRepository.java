package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.StepTemplateRepository;
import de.thonktank.autosecretary.domain.steps.StepPositionCompaction;

import java.util.ArrayList;
import java.util.List;

public final class RoomStepTemplateRepository implements StepTemplateRepository {
    private final StepTemplateDao dao;
    private final RoomIdQueries idQueries;
    private final TaskEntityMapper mapper = new TaskEntityMapper();

    public RoomStepTemplateRepository(AppDatabase database) {
        dao = database.stepTemplates();
        idQueries = new RoomIdQueries(database);
    }

    @Override public int nextTemplatePosition(TaskId id) {
        return dao.nextTemplatePosition(id.value);
    }

    @Override public void insertTemplates(List<TaskStepTemplate> steps) {
        if (!steps.isEmpty()) dao.insertTemplates(templateEntities(steps));
    }

    @Override public void updateTemplates(List<TaskStepTemplate> steps) {
        if (!steps.isEmpty() && dao.updateTemplates(templateEntities(steps)) != steps.size())
            throw new IllegalStateException("Missing step template during update");
    }

    private List<TaskStepEntity> templateEntities(List<TaskStepTemplate> steps) {
        List<TaskStepEntity> entities = new ArrayList<>(steps.size());
        for (TaskStepTemplate step : steps) entities.add(mapper.toEntity(step));
        return entities;
    }

    @Override public void deleteTemplates(List<String> ids) {
        for (int i = 0; i < ids.size(); i += RoomIdQueries.LIMIT)
            dao.deleteTemplates(ids.subList(i, Math.min(i + RoomIdQueries.LIMIT, ids.size())));
    }

    @Override public List<TaskStepTemplate> templates(TaskId taskId) {
        return mapTemplates(dao.templates(taskId.value));
    }

    @Override public List<TaskStepTemplate> allTemplates() {
        return mapTemplates(dao.allTemplates());
    }

    private List<TaskStepTemplate> mapTemplates(List<TaskStepEntity> entities) {
        List<TaskStepTemplate> result = new ArrayList<>(entities.size());
        for (TaskStepEntity entity : entities) result.add(mapper.toDomain(entity));
        return result;
    }

    @Override public List<TaskStepTemplate> templatesFor(List<TaskId> taskIds) {
        return mapTemplates(idQueries.byId(taskKeys(taskIds), dao::templatesFor));
    }

    private static List<String> taskKeys(List<TaskId> taskIds) {
        List<String> values = new ArrayList<>();
        for (TaskId id : taskIds) values.add(id.value);
        return values;
    }

    @Override public void compactTemplatePositions(TaskId taskId) {
        var rows = dao.positions(taskId.value);
        for (int index : StepPositionCompaction.changedIndices(rows, row -> row.position))
            dao.updateTemplatePosition(rows.get(index).id, index);
    }
}
