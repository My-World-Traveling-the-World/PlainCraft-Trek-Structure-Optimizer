package local.plaincraft.trekoptimizer.mixin;

import local.plaincraft.trekoptimizer.TrekStructureOptimizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.FeaturePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FeaturePoolElement.class)
public abstract class FeaturePoolElementMixin {
    @Shadow
    @Final
    private Holder<PlacedFeature> feature;

    @Inject(method = "place", at = @At("RETURN"))
    private void plaincraft$validatePredictedEmptyTrekFeature(
            StructureTemplateManager templateManager,
            WorldGenLevel level,
            StructureManager structureManager,
            ChunkGenerator generator,
            BlockPos position,
            BlockPos pivot,
            Rotation rotation,
            BoundingBox boundingBox,
            RandomSource random,
            LiquidSettings liquidSettings,
            boolean keepJigsaws,
            CallbackInfoReturnable<Boolean> callbackInfo) {
        ResourceLocation featureId = this.feature.unwrapKey().map(key -> key.location()).orElse(null);
        TrekStructureOptimizer.validateFeaturePlacement(
                featureId,
                position.getX(),
                position.getZ(),
                callbackInfo.getReturnValueZ());
    }
}
