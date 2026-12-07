package app.pequenos.passos.api.habit;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HabitGoalHistoryService {
    private final HabitGoalHistoryRepository repository;

    public HabitGoalHistoryService(HabitGoalHistoryRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<HabitGoalHistory> forExport(UUID accountId) {
        return repository.findAllForExport(accountId);
    }
}
