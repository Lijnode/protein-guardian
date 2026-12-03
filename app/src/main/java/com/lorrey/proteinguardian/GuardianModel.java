package com.lorrey.proteinguardian;

import android.app.Application;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

public final class GuardianModel extends AndroidViewModel {
    private static GuardianModel instance;
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    final MutableLiveData<Boolean> ready = new MutableLiveData<>(false);
    final MutableLiveData<String> error = new MutableLiveData<>();
    List<LogRecord> records;
    SessionTimer timer;
    private EncryptedStore store;

    static synchronized GuardianModel shared(Application application) {
        if (instance == null) instance = new GuardianModel(application);
        return instance;
    }

    public GuardianModel(@NonNull Application application) {
        super(application);
        DISK.execute(() -> {
            try {
                store = new EncryptedStore(application);
                List<LogRecord> data = store.records();
                SessionTimer draft = store.loadTimer();
                main.post(() -> {
                    records = data;
                    timer = draft;
                    ready.setValue(true);
                });
            } catch (Exception failure) {
                error.postValue("无法读取本机数据，请重新打开应用后重试。");
            }
        });
    }

    void draft() {
        String snapshot = EncryptedStore.snapshot(timer, SystemClock.elapsedRealtime());
        DISK.execute(() -> {
            try {
                store.saveDraft(snapshot);
            } catch (Exception failure) {
                error.postValue("计时草稿保存失败，请留在应用内重试。");
            }
        });
    }

    void changed() { ready.setValue(true); }

    void importRecords(List<LogRecord> incoming, IntConsumer success, Runnable failure) {
        DISK.execute(() -> {
            try {
                int added = store.importRecords(incoming);
                List<LogRecord> data = store.records();
                main.post(() -> {
                    records = data;
                    success.accept(added);
                });
            } catch (Exception error) {
                main.post(failure);
            }
        });
    }

    void write(LogRecord record, boolean delete, boolean finishTimer,
               Runnable success, Runnable failure) {
        DISK.execute(() -> {
            try {
                if (delete) store.delete(record.id());
                else store.save(record);
                List<LogRecord> data = store.records();
                if (finishTimer) {
                    try {
                        store.saveDraft(null);
                    } catch (Exception cleanupFailure) {
                        // Reopening reconciles the draft against the saved record ID.
                    }
                }
                main.post(() -> {
                    records = data;
                    if (finishTimer) {
                        timer = new SessionTimer();
                        getApplication().stopService(new Intent(getApplication(), TimerNotice.class));
                    }
                    success.run();
                });
            } catch (Exception writeFailure) {
                main.post(failure);
            }
        });
    }
}
