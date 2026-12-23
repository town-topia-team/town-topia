package com.alex.test.village.names;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.chat.VillageDamageAlerts;
import com.alex.test.village.claims.ClaimRank;
import com.alex.test.village.log.VillageLog;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Village names. Every village is given a name when it is founded ("Village of Evergreen", made up from two
 * halves, never one another village has) and goes by it, owned or not, until its owner names it something
 * else; a reset goes back to it. The name stays with the village when it changes hands or loses its owner;
 * only the owner or an operator can change it.
 *
 * <p>Every place that shows a village's name asks {@link #get}, saying how the name sits in the line
 * ({@link Form}). Another mod may register a {@link Formatter} to write a named village's name its own way
 * (for example "the City of Oakvale"); without one the name is shown as the owner typed it.
 */
public final class VillageNames {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Longest name, after trimming. */
    public static final int MAX_LENGTH = 32;

    /** How the name sits in the line it is shown in. */
    public enum Form {
        /** On its own: the Mayor's title, the entering title, map labels ("Oakvale"). */
        TITLE,
        /** Inside a sentence: "Welcome to ...", "entered ...", "belongs to ...". */
        IN_SENTENCE,
        /** Starting a sentence: "... does not want you here." */
        SENTENCE_START,
        /** The bare name the owner typed, for commands and the rename box. */
        NAME
    }

    /**
     * Writes a named village's name in a mod's own style. Called only for a village with a name;
     * {@code name} is that name. Null (or a throw) keeps the name as typed.
     */
    @FunctionalInterface
    public interface Formatter {
        @Nullable
        Component format(VillageManager village, String name, Form form);
    }

    @Nullable private static volatile Formatter formatter;

    private VillageNames() {}

    /** Sets the one formatter (the last mod to call this wins); null takes it away. */
    public static void setFormatter(@Nullable Formatter value) {
        formatter = value;
        VillageNameSync.markChanged();
    }

    /** Tells every player's game the names again, after a formatter's own setting for a village changed. */
    public static void namesChanged() {
        VillageNameSync.markChanged();
    }

    // ---------------------------------------------------------------------
    // Reading
    // ---------------------------------------------------------------------

    /** When a player first claimed or founded the village, as real-life time (ms since 1970); 0 for not yet. */
    public static long foundedAt(VillageManager village) {
        return village.rules().foundedAt();
    }

    /**
     * A player owns the village now: the first time, this is its founding date. Called on a claim, a Town Hall
     * token's founder and /village owner; for villages owned before this was saved, the first time the server
     * sees them (so their count starts on the day this version is installed).
     */
    public static void noteFounded(VillageManager village) {
        if (village.rules().foundedAt() > 0) return;
        village.rules().setFoundedAt(System.currentTimeMillis());
        village.markPersistentDataDirty();
        VillageNameSync.markChanged();
    }

    /** Whether the founding date is a calendar day an operator set (shown as that day in every time zone). */
    public static boolean foundedDateOnly(VillageManager village) {
        return village.rules().foundedDateOnly();
    }

    /** Sets the founding date (an operator correcting it for a village claimed before dates were kept). */
    public static void setFoundedAt(VillageManager village, long millis) {
        village.rules().setFoundedAt(millis);
        village.markPersistentDataDirty();
        VillageNameSync.markChanged();
    }

    /**
     * Sets the founding date to a calendar day (an operator's {@code /village founded <date>}): every player sees
     * that day, whatever their time zone.
     */
    public static void setFoundedDay(VillageManager village, java.time.LocalDate day) {
        village.rules().setFoundedAt(FoundedDate.millisOf(day), true);
        village.markPersistentDataDirty();
        VillageNameSync.markChanged();
    }

    /** The name the owner gave the village, "" for none. */
    public static String customName(VillageManager village) {
        return village.rules().name();
    }

    public static boolean hasCustomName(VillageManager village) {
        return !customName(village).isEmpty();
    }

    /** The village's name for this place in a line. */
    public static Component get(VillageManager village, Form form) {
        String name = customName(village);
        if (!name.isEmpty()) {
            if (form == Form.NAME) return Component.literal(name);
            Formatter current = formatter;
            if (current != null) {
                try {
                    Component styled = current.format(village, name, form);
                    if (styled != null) return styled;
                } catch (RuntimeException | LinkageError broken) {
                    LOGGER.warn("[Village names] A name formatter failed: {}", broken.toString());
                }
            }
            return Component.literal(name);
        }
        return defaultName(village, form);
    }

    /** As {@link #get}, as plain text (English on a server), for logs and plain-text answers. */
    public static String plain(VillageManager village, Form form) {
        return get(village, form).getString();
    }

    /**
     * What the village is called with no name of its own: the name it was founded with ("Village of Evergreen"),
     * owned or not. Only a village whose name could not be made yet (no world) goes by where it is.
     */
    public static Component defaultName(VillageManager village, Form form) {
        String generated = generatedName(village);
        if (!generated.isEmpty()) {
            return switch (form) {
                case IN_SENTENCE -> Tr.c("village.dynamicvillages.name.generated", "the Village of %s", generated);
                case SENTENCE_START -> Tr.c("village.dynamicvillages.name.generated_start", "The Village of %s", generated);
                default -> Tr.c("village.dynamicvillages.name.generated_title", "Village of %s", generated);
            };
        }
        BlockPos at = village.getBellPos();
        if (at == null) {
            return form == Form.IN_SENTENCE ? Tr.c("village.dynamicvillages.name.somewhere", "a village")
                    : Tr.c("village.dynamicvillages.name.somewhere_title", "A village");
        }
        return switch (form) {
            case IN_SENTENCE -> Tr.c("village.dynamicvillages.name.unowned", "the village at %s, %s", at.getX(), at.getZ());
            case SENTENCE_START -> Tr.c("village.dynamicvillages.name.unowned_start", "The village at %s, %s", at.getX(), at.getZ());
            default -> Tr.c("village.dynamicvillages.name.unowned_title", "Village at %s, %s", at.getX(), at.getZ());
        };
    }

    /**
     * The name the village was founded with ("Evergreen"), made now if it has none yet (a new village, or one
     * from before names); "" when it cannot be made yet (the village has no world).
     */
    public static String generatedName(VillageManager village) {
        String generated = village.rules().generatedName();
        ServerLevel level = village.getLevel();
        if (!generated.isEmpty() || level == null) return generated;
        java.util.Set<String> taken = new java.util.HashSet<>();
        for (VillageManagerRegistry.NameOf other : VillageManagerRegistry.get(level.getServer()).villageNames()) {
            if (!other.name().isEmpty()) {
                String custom = key(other.name());
                taken.add(custom);
                // a generated "Oakvale" is shown as "Village of Oakvale": a custom "Village of Oakvale" has it
                if (custom.startsWith(VILLAGE_OF) && custom.length() > VILLAGE_OF.length()) {
                    taken.add(custom.substring(VILLAGE_OF.length()));
                }
            }
            if (!other.generatedName().isEmpty()) taken.add(key(other.generatedName()));
        }
        generated = VillageNameGenerator.make(level.getRandom(), taken);
        village.rules().setGeneratedName(generated);
        village.markPersistentDataDirty();
        VillageNameSync.markChanged();
        return generated;
    }

    // ---------------------------------------------------------------------
    // Checking a name
    // ---------------------------------------------------------------------

    /** A checked name ({@code error} null), or why it was refused. */
    public record Checked(String name, @Nullable Component error) {
        public boolean ok() {
            return error == null;
        }
    }

    /**
     * Tidies and checks a typed name: trimmed, runs of spaces made one, 1 to {@link #MAX_LENGTH} characters of
     * letters (any language), numbers, spaces and {@code ' - . &}. Does not check whether it is taken.
     */
    public static Checked check(@Nullable String typed) {
        // Trailing full stops go: lines put their own after the name ("now called Oakvale Co..").
        String tidy = typed == null ? "" : typed.strip().replaceAll("\\s+", " ");
        String name = tidy.replaceAll("[.\\s]+$", "");
        if (tidy.isEmpty()) return new Checked("", Tr.c("chat.dynamicvillages.name.empty", "Type a name first."));
        if (name.isEmpty()) {
            return new Checked(tidy, Tr.c("chat.dynamicvillages.name.no_letters",
                    "A name needs at least one letter or number."));
        }
        if (name.length() > MAX_LENGTH) {
            return new Checked(name, Tr.c("chat.dynamicvillages.name.too_long",
                    "Names can be up to %s characters.", MAX_LENGTH));
        }
        boolean hasLetter = false;
        for (int i = 0; i < name.length(); ) {
            int c = name.codePointAt(i);
            i += Character.charCount(c);
            if (Character.isLetterOrDigit(c)) {
                hasLetter = true;
                continue;
            }
            if (c == ' ' || c == '\'' || c == '-' || c == '.' || c == '&') continue;
            return new Checked(name, Tr.c("chat.dynamicvillages.name.bad_character",
                    "Names can only have letters, numbers, spaces and ' - . &"));
        }
        if (!hasLetter) {
            return new Checked(name, Tr.c("chat.dynamicvillages.name.no_letters",
                    "A name needs at least one letter or number."));
        }
        return new Checked(name, null);
    }

    /** {@link #key} of "Village of ", the words a generated name is shown with. */
    private static final String VILLAGE_OF = "villageof";

    /** What two names are compared by: lower case, letters and numbers only ("Oak Vale" = "oakvale"). */
    public static String key(String name) {
        StringBuilder out = new StringBuilder(name.length());
        String lower = name.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); ) {
            int c = lower.codePointAt(i);
            i += Character.charCount(c);
            if (Character.isLetterOrDigit(c)) out.appendCodePoint(c);
        }
        return out.toString();
    }

    /**
     * Another village already goes by this name: its own name, or the name it was founded with (kept for it, as
     * a reset goes back to it; "Evergreen" and "Village of Evergreen" both count). Null when free. Paused
     * villages and those in dimensions not loaded yet count too.
     */
    @Nullable
    public static VillageManagerRegistry.NameOf takenBy(MinecraftServer server, VillageManager village, String name) {
        String wanted = key(name);
        for (VillageManagerRegistry.NameOf other : VillageManagerRegistry.get(server).villageNames()) {
            if (other.villageId().equals(village.getVillageId())) continue;
            if (!other.name().isEmpty() && (key(other.name()).equals(wanted)
                    || key("Village of " + other.name()).equals(wanted)
                    || key(other.name()).equals(key("Village of " + name)))) return other;
            if (!other.generatedName().isEmpty() && (key(other.generatedName()).equals(wanted)
                    || key("Village of " + other.generatedName()).equals(wanted))) return other;
        }
        return null;
    }

    // ---------------------------------------------------------------------
    // Renaming
    // ---------------------------------------------------------------------

    /** The owner, or an operator (permission level 2). Null player: the server console. */
    public static boolean mayRename(@Nullable ServerPlayer player, VillageManager village) {
        if (player == null || player.hasPermissions(2)) return true;
        return village.claim().hasOwner() && village.claim().isOwner(player.getUUID());
    }

    /** Why this player may not rename the village, for a refusal. */
    public static Component renameRefusal(VillageManager village) {
        return village.claim().hasOwner()
                ? Tr.c("chat.dynamicvillages.name.owner_only", "Only %s, the owner, or an operator can rename %s.",
                        village.claim().ownerName(), get(village, Form.IN_SENTENCE))
                : Tr.c("chat.dynamicvillages.name.op_only", "Only an operator can rename a village nobody owns.");
    }

    /**
     * Names the village, or gives back its original name when {@code typed} is null or blank. Checks the rights,
     * the name and that no other village has it; then saves it, tells the village, adds a Village Log line and
     * tells other mods ({@link VillageRenamedEvent}). Returns null when done, else why not.
     */
    @Nullable
    public static Component rename(MinecraftServer server, @Nullable ServerPlayer by, VillageManager village,
                                   @Nullable String typed) {
        if (!mayRename(by, village)) return renameRefusal(village);
        boolean reset = typed == null || typed.isBlank();
        String old = customName(village);
        String name = "";
        if (!reset) {
            Checked checked = check(typed);
            if (!checked.ok()) return checked.error();
            name = checked.name();
            if (name.equals(old)) {
                return Tr.c("chat.dynamicvillages.name.same", "The village is already called %s.", name);
            }
            VillageManagerRegistry.NameOf other = takenBy(server, village, name);
            if (other != null) {
                String theirs = !other.name().isEmpty() ? other.name() : "Village of " + other.generatedName();
                return Tr.c("chat.dynamicvillages.name.taken", "Another village is already called %s. Pick another name.", theirs);
            }
        } else if (old.isEmpty()) {
            // Nothing of ours to reset, but another mod's own parts (a style) may still go back with the event.
            MinecraftForge.EVENT_BUS.post(new VillageRenamedEvent(village, old, "", by));
            VillageNameSync.markChanged();
            return null;
        }
        village.rules().setName(name);
        village.markPersistentDataDirty();
        MinecraftForge.EVENT_BUS.post(new VillageRenamedEvent(village, old, name, by));
        VillageNameSync.markChanged();

        String who = by == null ? "The server" : by.getGameProfile().getName();
        LOGGER.info("[Village names] {} {} village {} at {}: \"{}\" -> \"{}\"", who, reset ? "reset" : "renamed",
                village.getVillageId(), village.getBellPos(), old, name);
        Component line = reset
                ? Tr.c("chat.dynamicvillages.name.reset_line", "%s gave the village back its first name, %s.",
                        who, defaultName(village, Form.TITLE))
                : Tr.c("chat.dynamicvillages.name.renamed_line", "%s renamed the village to %s.",
                        who, get(village, Form.TITLE));
        ServerLevel level = village.getLevel();
        if (level != null) {
            BlockPos at = village.getBellPos() != null ? village.getBellPos() : BlockPos.ZERO;
            VillageLog.record(village, level, VillageLog.Kind.TOWN_HALL, line, null, at);
            tellVillage(village, level, line);
        }
        return null;
    }

    /** "[Village] Anna renamed the village to Oakvale.": everyone inside, and the owner and Officers anywhere. */
    private static void tellVillage(VillageManager village, ServerLevel level, Component line) {
        List<ServerPlayer> audience = new ArrayList<>(VillageDamageAlerts.playersInsideTown(village, level));
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            ClaimRank rank = village.claim().rankOf(player.getUUID());
            if ((rank == ClaimRank.OWNER || rank == ClaimRank.OFFICER) && !audience.contains(player)) audience.add(player);
        }
        MutableComponent message = Component.literal("[Village] ").withStyle(ChatFormatting.GOLD)
                .append(line.copy().withStyle(ChatFormatting.WHITE));
        for (ServerPlayer player : audience) player.sendSystemMessage(message);
    }
}
