package local.plaincraft.trekoptimizer;

import java.util.Optional;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PlainCraftTrekStructureOptimizer implements ModInitializer {
    public static final String MOD_ID = "plaincraft_trek_structure_optimizer";
    public static final String SUPPORTED_TREK_VERSION = "1-B0.6.2";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        TrekOptimizationConfig config = TrekOptimizationConfig.load(
                FabricLoader.getInstance().getConfigDir().resolve("plaincraft-trek-structure-optimizer.properties"));
        Optional<ModContainer> trek = FabricLoader.getInstance().getModContainer("mr_trek");
        if (trek.isEmpty()) {
            LOGGER.warn("[PlainCraft Trek Optimizer] Trek is absent; optimizer disabled.");
            return;
        }
        String trekVersion = trek.get().getMetadata().getVersion().getFriendlyString();
        if (!SUPPORTED_TREK_VERSION.equals(trekVersion)) {
            LOGGER.warn(
                    "[PlainCraft Trek Optimizer] Unsupported Trek version {}; expected {}. Optimizer disabled fail-safe.",
                    trekVersion,
                    SUPPORTED_TREK_VERSION);
            return;
        }
        TrekStructureOptimizer.initialize(config, trekVersion);
    }
}
