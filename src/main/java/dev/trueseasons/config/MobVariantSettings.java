package dev.trueseasons.config;

import dev.trueseasons.api.Season;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;

public record MobVariantSettings(boolean enabled, Rules summer, Rules winter) {
    public record Rules(double chance, Map<EntityType, EntityType> replacements) {
        private static final Rules NONE = new Rules(0, Map.of());

        public Rules {
            replacements = Map.copyOf(replacements);
        }
    }

    static MobVariantSettings read(ConfigurationSection config) {
        if (!config.isBoolean("enabled")) throw new IllegalArgumentException("mobs.yml: enabled must be true or false");
        return new MobVariantSettings(config.getBoolean("enabled"), read(config, "summer"), read(config, "winter"));
    }

    public Rules rules(Season season) {
        if (!enabled) return Rules.NONE;
        return switch (season) {
            case SUMMER -> summer;
            case WINTER -> winter;
            default -> Rules.NONE;
        };
    }

    private static Rules read(ConfigurationSection config, String season) {
        String path = "mobs.yml: " + season;
        Object value = config.get(season + ".chance");
        double chance = value instanceof Number number ? number.doubleValue() : Double.NaN;
        if (!Double.isFinite(chance) || chance < 0 || chance > 1)
            throw new IllegalArgumentException(path + ".chance must be a number from 0 to 1");

        List<?> entries = config.getList(season + ".replacements");
        if (entries == null) throw new IllegalArgumentException(path + ".replacements must be a list");
        var replacements = new EnumMap<EntityType, EntityType>(EntityType.class);
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> rule))
                throw new IllegalArgumentException(path + ".replacements needs a from and to mob for each entry");
            EntityType from = mobType(rule.get("from"), path);
            EntityType to = mobType(rule.get("to"), path);
            if (from == to || from.getSpawnCategory() != to.getSpawnCategory())
                throw new IllegalArgumentException(path + ": replacement mobs must differ and share a spawn category: "
                    + from.getKey() + " -> " + to.getKey());
            if (replacements.putIfAbsent(from, to) != null)
                throw new IllegalArgumentException(path + ": duplicate replacement for " + from.getKey());
        }
        return new Rules(chance, replacements);
    }

    private static EntityType mobType(Object value, String path) {
        if (value instanceof String name) {
            String key = name.trim().toLowerCase(Locale.ROOT);
            if (!key.contains(":")) key = "minecraft:" + key;
            for (EntityType type : EntityType.values()) {
                Class<?> entityClass = type.getEntityClass();
                if (entityClass != null && type.isSpawnable() && Mob.class.isAssignableFrom(entityClass)
                    && type.getKey().asString().equals(key)) return type;
            }
        }
        throw new IllegalArgumentException(path + ": unknown or unspawnable mob " + value);
    }
}
