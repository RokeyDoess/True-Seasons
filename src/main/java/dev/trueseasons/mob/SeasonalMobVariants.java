package dev.trueseasons.mob;

import dev.trueseasons.api.Season;
import dev.trueseasons.config.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.plugin.java.JavaPlugin;

public final class SeasonalMobVariants implements Listener {
    private record Pending(Mob source, EntityType target, Settings settings, Season season) {}

    private final JavaPlugin plugin;
    private final Supplier<Settings> settings;
    private final Supplier<Season> season;
    private final Predicate<World> active;
    private final List<Pending> pending = new ArrayList<>();
    private boolean spawningReplacement;

    public SeasonalMobVariants(JavaPlugin plugin, Supplier<Settings> settings, Supplier<Season> season,
                               Predicate<World> active) {
        this.plugin = plugin;
        this.settings = settings;
        this.season = season;
        this.active = active;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (spawningReplacement || event.getSpawnReason() != SpawnReason.NATURAL) return;
        Settings config = settings.get();
        Season current = season.get();
        var rules = config.mobs.rules(current);
        EntityType target = rules.replacements().get(event.getEntityType());
        if (target == null || rules.chance() == 0 || !(event.getEntity() instanceof Mob source)
            || !active.test(source.getWorld())) return;
        if (rules.chance() < 1 && ThreadLocalRandom.current().nextDouble() >= rules.chance()) return;

        // Let vanilla finish accounting for the original natural spawn before swapping it.
        if (pending.isEmpty()) Bukkit.getScheduler().runTask(plugin, this::replacePending);
        pending.add(new Pending(source, target, config, current));
    }

    private void replacePending() {
        try {
            spawningReplacement = true;
            for (Pending entry : pending) {
                if (settings.get() == entry.settings() && season.get() == entry.season()) replace(entry);
            }
        } finally {
            spawningReplacement = false;
            pending.clear();
        }
    }

    private void replace(Pending entry) {
        Mob source = entry.source();
        if (!source.isValid() || !source.isEmpty() || source.isInsideVehicle() || source.isLeashed()
            || source.customName() != null) return;
        World world = source.getWorld();
        if (!active.test(world)) return;
        Location location = source.getLocation();
        if (!location.isChunkLoaded() || !entry.settings().climate.applies(entry.season(),
            world.getBiome(location.getBlockX(), location.getBlockY(), location.getBlockZ()).getKey().asString())) return;

        var replacement = world.spawnEntity(location, entry.target(), SpawnReason.NATURAL, entity -> {
            if (source instanceof Ageable original && entity instanceof Ageable variant) {
                if (original.isAdult()) variant.setAdult();
                else variant.setBaby();
            }
        });
        if (replacement.isValid()) source.remove();
    }
}
