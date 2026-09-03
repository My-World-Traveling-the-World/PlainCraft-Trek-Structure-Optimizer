package local.plaincraft.trekoptimizer;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.structure.Structure;

public final class TrekStructureOptimizer {
    private static final String NAMESPACE = "trek";
    private static final String PATH_PREFIX = "monster_room/";
    private static final int RARITY_CHANCE = 800;
    private static final int LOWER_COUNT = 4;
    private static final int UPPER_COUNT = 10;
    private static final int LOWER_Y_ABOVE_BOTTOM = 30;
    private static final int UPPER_Y_BELOW_OCEAN_FLOOR = 70;
    private static final long HASH_GOLDEN_RATIO = 0x9E3779B97F4A7C15L;
    private static final Map<Structure, Integer> STRUCTURE_ORDINALS = new ConcurrentHashMap<>();
    private static final Map<SampleKey, Boolean> PENDING_SAMPLES = new ConcurrentHashMap<>();
    private static final AtomicBoolean ACTIVE = new AtomicBoolean();
    private static final AtomicLong NEXT_LOG = new AtomicLong();
    private static final LongAdder CALLS = new LongAdder();
    private static final LongAdder PREDICTED_EMPTY = new LongAdder();
    private static final LongAdder PREDICTED_PRESENT = new LongAdder();
    private static final LongAdder BIOME_VALID = new LongAdder();
    private static final LongAdder BIOME_INVALID = new LongAdder();
    private static final LongAdder SKIPPED_EMPTY = new LongAdder();
    private static final LongAdder FAST_REJECTED_BIOME = new LongAdder();
    private static final LongAdder VALIDATION_SAMPLES = new LongAdder();
    private static final LongAdder VALIDATED_EMPTY = new LongAdder();
    private static final LongAdder PARITY_MISMATCHES = new LongAdder();
    private static final LongAdder ORDINAL_FAILURES = new LongAdder();
    private static volatile TrekOptimizationConfig config = new TrekOptimizationConfig(false, 1, 4_096);

    private TrekStructureOptimizer() {
    }

    public static void initialize(TrekOptimizationConfig loadedConfig, String trekVersion) {
        config = loadedConfig;
        ACTIVE.set(loadedConfig.enabled());
        NEXT_LOG.set(loadedConfig.logInterval());
        PlainCraftTrekStructureOptimizer.LOGGER.info(
                "[PlainCraft Trek Optimizer] active={}, Trek={}, validationSampleRate=1/{}, logInterval={}. "
                        + "Visible room placement remains deterministic; empty StructureStart metadata is omitted.",
                loadedConfig.enabled(),
                trekVersion,
                loadedConfig.validationSampleRate() == 0 ? "disabled" : loadedConfig.validationSampleRate(),
                loadedConfig.logInterval());
        Runtime.getRuntime().addShutdownHook(new Thread(TrekStructureOptimizer::logTelemetry, "PlainCraft Trek optimizer summary"));
    }

    public static Decision evaluate(
            ChunkGenerator generator,
            RegistryAccess registryAccess,
            RandomState randomState,
            long worldSeed,
            ChunkAccess chunk,
            ChunkPos chunkPos,
            Structure structure,
            ResourceLocation structureId) {
        Variant variant = Variant.from(structureId);
        if (!ACTIVE.get() || variant == null) {
            return Decision.PASS_THROUGH;
        }

        CALLS.increment();
        Registry<Structure> registry = registryAccess.registryOrThrow(Registries.STRUCTURE);
        int structureOrdinal = STRUCTURE_ORDINALS.computeIfAbsent(
                structure, ignored -> findStructureOrdinal(registry, structure));
        if (structureOrdinal < 0) {
            ORDINAL_FAILURES.increment();
            maybeLog();
            return Decision.PASS_THROUGH;
        }

        if (predictsAnyPlacement(worldSeed, chunkPos, structure, structureOrdinal, variant.count())) {
            PREDICTED_PRESENT.increment();
            maybeLog();
            return Decision.PASS_THROUGH;
        }
        PREDICTED_EMPTY.increment();

        int blockX = chunkPos.getMinBlockX();
        int blockZ = chunkPos.getMinBlockZ();
        int blockY = variant.upper()
                ? generator.getFirstFreeHeight(
                                blockX,
                                blockZ,
                                Heightmap.Types.OCEAN_FLOOR_WG,
                                chunk,
                                randomState)
                        - UPPER_Y_BELOW_OCEAN_FLOOR
                : chunk.getMinBuildHeight() + LOWER_Y_ABOVE_BOTTOM;
        Holder<Biome> biome = generator.getBiomeSource().getNoiseBiome(
                QuartPos.fromBlock(blockX),
                QuartPos.fromBlock(blockY),
                QuartPos.fromBlock(blockZ),
                randomState.sampler());
        if (!structure.biomes().contains(biome)) {
            BIOME_INVALID.increment();
            FAST_REJECTED_BIOME.increment();
            maybeLog();
            return Decision.RETURN_FALSE;
        }
        BIOME_VALID.increment();

        if (isValidationSample(worldSeed, chunkPos, variant, config.validationSampleRate())) {
            SampleKey sampleKey = new SampleKey(structureId, chunkPos.x, chunkPos.z);
            PENDING_SAMPLES.put(sampleKey, Boolean.TRUE);
            VALIDATION_SAMPLES.increment();
            maybeLog();
            return Decision.PASS_THROUGH;
        }

        SKIPPED_EMPTY.increment();
        maybeLog();
        return Decision.RETURN_TRUE;
    }

    public static void validateFeaturePlacement(ResourceLocation featureId, int blockX, int blockZ, boolean placed) {
        if (!ACTIVE.get() || Variant.from(featureId) == null) {
            return;
        }
        SampleKey key = new SampleKey(featureId, Math.floorDiv(blockX, 16), Math.floorDiv(blockZ, 16));
        if (PENDING_SAMPLES.remove(key) == null) {
            return;
        }
        if (placed) {
            PARITY_MISMATCHES.increment();
            PlainCraftTrekStructureOptimizer.LOGGER.error(
                    "[PlainCraft Trek Optimizer] PARITY MISMATCH: predicted empty but Trek placed {} at chunk {},{}. "
                            + "Set enabled=false before generating more chunks.",
                    featureId,
                    key.chunkX(),
                    key.chunkZ());
        } else {
            VALIDATED_EMPTY.increment();
        }
        maybeLog();
    }

    static boolean predictsAnyPlacement(
            long worldSeed,
            ChunkPos chunkPos,
            Structure structure,
            int structureOrdinal,
            int count) {
        WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(0L));
        long decorationSeed = random.setDecorationSeed(worldSeed, chunkPos.getMinBlockX(), chunkPos.getMinBlockZ());
        random.setFeatureSeed(decorationSeed, structureOrdinal, structure.step().ordinal());
        float threshold = 1.0F / RARITY_CHANCE;
        for (int attempt = 0; attempt < count; attempt++) {
            if (random.nextFloat() < threshold) {
                return true;
            }
        }
        return false;
    }

    private static int findStructureOrdinal(Registry<Structure> registry, Structure target) {
        int ordinal = 0;
        for (Structure candidate : registry) {
            if (candidate.step() != target.step()) {
                continue;
            }
            if (candidate == target) {
                return ordinal;
            }
            ordinal++;
        }
        return -1;
    }

    private static boolean isValidationSample(long worldSeed, ChunkPos chunkPos, Variant variant, int sampleRate) {
        if (sampleRate <= 0) {
            return false;
        }
        if (sampleRate == 1) {
            return true;
        }
        long value = ChunkPos.asLong(chunkPos.x, chunkPos.z)
                ^ worldSeed
                ^ (HASH_GOLDEN_RATIO * (variant.ordinal() + 1L));
        return Long.remainderUnsigned(mix64(value), sampleRate) == 0L;
    }

    private static long mix64(long value) {
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        return value ^ value >>> 31;
    }

    private static void maybeLog() {
        long calls = CALLS.sum();
        long target = NEXT_LOG.get();
        if (calls < target || !NEXT_LOG.compareAndSet(target, target + config.logInterval())) {
            return;
        }
        logTelemetry();
    }

    public static void logTelemetry() {
        if (!ACTIVE.get()) {
            return;
        }
        PlainCraftTrekStructureOptimizer.LOGGER.info(
                "[PlainCraft Trek Optimizer] calls={}, predictedEmpty={}, predictedPresent={}, biomeValid={}, "
                        + "biomeInvalid={}, skippedEmpty={}, fastRejectedBiome={}, samples={}, validated={}, "
                        + "mismatch={}, pending={}, ordinalFailures={}.",
                CALLS.sum(),
                PREDICTED_EMPTY.sum(),
                PREDICTED_PRESENT.sum(),
                BIOME_VALID.sum(),
                BIOME_INVALID.sum(),
                SKIPPED_EMPTY.sum(),
                FAST_REJECTED_BIOME.sum(),
                VALIDATION_SAMPLES.sum(),
                VALIDATED_EMPTY.sum(),
                PARITY_MISMATCHES.sum(),
                PENDING_SAMPLES.size(),
                ORDINAL_FAILURES.sum());
    }

    public enum Decision {
        PASS_THROUGH,
        RETURN_FALSE,
        RETURN_TRUE
    }

    private enum Variant {
        LOWER_DEEP_DARK("monster_room/lower/deep_dark", false, LOWER_COUNT),
        LOWER_DEFAULT("monster_room/lower/default", false, LOWER_COUNT),
        LOWER_DRIPSTONE("monster_room/lower/dripstone", false, LOWER_COUNT),
        LOWER_LUSH("monster_room/lower/lush", false, LOWER_COUNT),
        UPPER_DEFAULT("monster_room/upper/default", true, UPPER_COUNT),
        UPPER_DRIPSTONE("monster_room/upper/dripstone", true, UPPER_COUNT),
        UPPER_LUSH("monster_room/upper/lush", true, UPPER_COUNT),
        UPPER_OAK("monster_room/upper/oak", true, UPPER_COUNT);

        private static final Map<String, Variant> BY_PATH = Map.ofEntries(
                Map.entry(LOWER_DEEP_DARK.path, LOWER_DEEP_DARK),
                Map.entry(LOWER_DEFAULT.path, LOWER_DEFAULT),
                Map.entry(LOWER_DRIPSTONE.path, LOWER_DRIPSTONE),
                Map.entry(LOWER_LUSH.path, LOWER_LUSH),
                Map.entry(UPPER_DEFAULT.path, UPPER_DEFAULT),
                Map.entry(UPPER_DRIPSTONE.path, UPPER_DRIPSTONE),
                Map.entry(UPPER_LUSH.path, UPPER_LUSH),
                Map.entry(UPPER_OAK.path, UPPER_OAK));

        private final String path;
        private final boolean upper;
        private final int count;

        Variant(String path, boolean upper, int count) {
            this.path = path;
            this.upper = upper;
            this.count = count;
        }

        static Variant from(ResourceLocation id) {
            if (id == null || !NAMESPACE.equals(id.getNamespace()) || !id.getPath().startsWith(PATH_PREFIX)) {
                return null;
            }
            return BY_PATH.get(id.getPath());
        }

        boolean upper() {
            return this.upper;
        }

        int count() {
            return this.count;
        }
    }

    private record SampleKey(ResourceLocation featureId, int chunkX, int chunkZ) {
    }
}
