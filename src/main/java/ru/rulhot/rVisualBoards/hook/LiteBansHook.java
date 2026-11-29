package ru.rulhot.rVisualBoards.hook;

import litebans.api.Database;
import litebans.api.Entry;
import litebans.api.Events;
import ru.rulhot.rVisualBoards.model.PunishmentStatus;

import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

import static java.util.concurrent.CompletableFuture.completedFuture;

final class LiteBansHook implements PunishmentHook {

    @Override
    public CompletionStage<PunishmentStatus> lookup(UUID id) {
        Database database = Database.get();
        return completedFuture(database.isPlayerBanned(id, null, Database.ANY_SERVER_SCOPE)
                ? PunishmentStatus.BANNED : PunishmentStatus.NONE);
    }

    @Override
    public Runnable onBanChange(Consumer<String> invalidate) {
        Events events = Events.get();
        var listener = new Events.Listener() {
            @Override
            public void entryAdded(Entry entry) {
                if ("ban".equalsIgnoreCase(entry.getType())) invalidate.accept(entry.getUuid());
            }

            @Override
            public void entryRemoved(Entry entry) {
                entryAdded(entry);
            }
        };
        events.register(listener);
        return () -> events.unregister(listener);
    }
}
