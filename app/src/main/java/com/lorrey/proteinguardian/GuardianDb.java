package com.lorrey.proteinguardian;

import androidx.annotation.NonNull;
import androidx.room.Dao;
import androidx.room.Database;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.PrimaryKey;
import androidx.room.Query;
import androidx.room.RoomDatabase;
import java.util.List;

@Database(entities = GuardianDb.Entry.class, version = 1, exportSchema = false)
public abstract class GuardianDb extends RoomDatabase {
    @Entity(tableName = "records", indices = @Index("recordDateKey"))
    public static class Entry {
        @PrimaryKey @NonNull public String id = "";
        @NonNull public String recordDateKey = "";
        @NonNull public byte[] payload = new byte[0];
    }

    @Dao
    public interface Records {
        @Query("SELECT * FROM records") List<Entry> all();
        @Insert(onConflict = OnConflictStrategy.REPLACE) void save(Entry entry);
        @Insert void insertAll(List<Entry> entries);
        @Query("SELECT EXISTS(SELECT 1 FROM records WHERE id = :id)") boolean exists(String id);
        @Query("DELETE FROM records WHERE id = :id") void delete(String id);
    }

    public abstract Records records();
}
