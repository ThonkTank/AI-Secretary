package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface CapacityDao {
    @Query("SELECT * FROM capacity_resources ORDER BY normalizedName, id")
    List<CapacityResourceEntity> all();

    @Query("SELECT * FROM capacity_resources WHERE id IN (:ids) ORDER BY id")
    List<CapacityResourceEntity> byId(List<String> ids);

    class NameOwner {
        public String normalizedName, id;
    }

    @Query("SELECT normalizedName, id FROM capacity_resources WHERE normalizedName IN (:names) ORDER BY normalizedName")
    List<NameOwner> byName(List<String> names);

    @Query("UPDATE capacity_resources SET normalizedName=:temporary WHERE id=:id AND normalizedName=:previous")
    int releaseName(String id, String previous, String temporary);

    @Insert void insert(List<CapacityResourceEntity> resources);
    @Update int update(List<CapacityResourceEntity> resources);
}
