package de.thonktank.autosecretary;

import de.thonktank.autosecretary.data.local.ComboEntity;
import de.thonktank.autosecretary.data.local.OccurrenceEntity;
import de.thonktank.autosecretary.data.local.OccurrenceStepEntity;
import de.thonktank.autosecretary.data.local.RepetitionResultEntity;
import de.thonktank.autosecretary.data.local.RewardBookingEntity;
import de.thonktank.autosecretary.data.local.StatsEntity;
import de.thonktank.autosecretary.data.local.CatalogDao;
import de.thonktank.autosecretary.data.local.FlowOfferDao;
import de.thonktank.autosecretary.data.local.CapacityDao;
import de.thonktank.autosecretary.data.local.FlowDefinitionDao;
import de.thonktank.autosecretary.data.local.FlowRunDao;
import de.thonktank.autosecretary.data.local.ExecutionStepDao;
import de.thonktank.autosecretary.data.local.StepTemplateDao;
import de.thonktank.autosecretary.data.local.StepTransferDao;
import de.thonktank.autosecretary.data.local.StepEditDao;
import de.thonktank.autosecretary.data.local.OccurrenceDao;
import de.thonktank.autosecretary.data.local.RewardDao;
import de.thonktank.autosecretary.data.local.TodayPlacementDao;
import de.thonktank.autosecretary.data.local.TaskEntity;
import de.thonktank.autosecretary.data.local.TaskScheduleEntity;
import de.thonktank.autosecretary.data.local.TaskStepEntity;
import de.thonktank.autosecretary.data.local.TimerSessionEntity;
import de.thonktank.autosecretary.data.local.TimerSessionDao;
import de.thonktank.autosecretary.data.local.ComboObligationEntity;
import de.thonktank.autosecretary.data.local.ComboDecayEventEntity;
import de.thonktank.autosecretary.data.local.CapacityResourceEntity;
import de.thonktank.autosecretary.data.local.FlowCandidateEntity;
import de.thonktank.autosecretary.data.local.FlowTaskSheetPlacementEntity;
import de.thonktank.autosecretary.data.local.StepResourceLeaseEntity;
import de.thonktank.autosecretary.data.local.AgentMessageEntity;
import de.thonktank.autosecretary.data.local.AgentProposalEntity;
import de.thonktank.autosecretary.data.local.AgentDao;

import de.thonktank.autosecretary.data.local.TaskWriteReceiptEntity;

import androidx.room.Database;
import androidx.room.RoomDatabase;

@Database(entities = {de.thonktank.autosecretary.data.local.TaskResumptionEntity.class, de.thonktank.autosecretary.data.local.TodayHiddenItemEntity.class, de.thonktank.autosecretary.data.local.MigrationRecoveryEntity.class, de.thonktank.autosecretary.data.local.TodayPlacementEntity.class, TaskEntity.class, TaskStepEntity.class, OccurrenceEntity.class,
        OccurrenceStepEntity.class, StatsEntity.class, ComboEntity.class,
        RewardBookingEntity.class,
        RepetitionResultEntity.class, TaskScheduleEntity.class,
        TimerSessionEntity.class, ComboObligationEntity.class, ComboDecayEventEntity.class,
        CapacityResourceEntity.class, de.thonktank.autosecretary.data.local.FlowDefinitionEdgeEntity.class,
        de.thonktank.autosecretary.data.local.FlowStepWaitEntity.class,
        de.thonktank.autosecretary.data.local.FlowEditorSaveEntity.class,
        StepResourceLeaseEntity.class, de.thonktank.autosecretary.data.local.GraphRunEntity.class,
        de.thonktank.autosecretary.data.local.GraphRunStepEntity.class,
        de.thonktank.autosecretary.data.local.GraphRunResourceEntity.class,
        de.thonktank.autosecretary.data.local.GraphRunEdgeEntity.class, FlowCandidateEntity.class,
        FlowTaskSheetPlacementEntity.class, AgentMessageEntity.class, AgentProposalEntity.class, TaskWriteReceiptEntity.class},
        version = DatabaseContract.VERSION,
        exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {
    public abstract CatalogDao catalog();
    public abstract ExecutionStepDao steps();
    public abstract StepTemplateDao stepTemplates();
    public abstract StepTransferDao stepTransfers();
    public abstract StepEditDao stepEdits();
    public abstract OccurrenceDao occurrences();
    public abstract RewardDao rewards();
    public abstract TodayPlacementDao todayPlacements();
    public abstract FlowOfferDao flowOffers();
    public abstract CapacityDao capacities();
    public abstract FlowDefinitionDao flowDefinitions();
    public abstract FlowRunDao flowRuns();
    public abstract TimerSessionDao timers();
    public abstract AgentDao agent();
}
