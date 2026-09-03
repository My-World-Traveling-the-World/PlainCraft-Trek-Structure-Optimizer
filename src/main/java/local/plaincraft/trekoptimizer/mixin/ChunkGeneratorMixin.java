package local.plaincraft.trekoptimizer.mixin;

import local.plaincraft.trekoptimizer.TrekStructureOptimizer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ChunkGenerator.class, priority = 900)
public abstract class ChunkGeneratorMixin {
    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
    private void plaincraft$eliminateDeterministicEmptyTrekStart(
            StructureSet.StructureSelectionEntry entry,
            StructureManager structureManager,
            RegistryAccess registryAccess,
            RandomState randomState,
            StructureTemplateManager templateManager,
            long seed,
            ChunkAccess chunk,
            ChunkPos chunkPos,
            SectionPos sectionPos,
            CallbackInfoReturnable<Boolean> callbackInfo) {
        Structure structure = entry.structure().value();
        ResourceLocation structureId = registryAccess.registryOrThrow(Registries.STRUCTURE).getKey(structure);
        TrekStructureOptimizer.Decision decision = TrekStructureOptimizer.evaluate(
                (ChunkGenerator) (Object) this,
                registryAccess,
                randomState,
                seed,
                chunk,
                chunkPos,
                structure,
                structureId);
        if (decision == TrekStructureOptimizer.Decision.RETURN_FALSE) {
            callbackInfo.setReturnValue(false);
        } else if (decision == TrekStructureOptimizer.Decision.RETURN_TRUE) {
            callbackInfo.setReturnValue(true);
        }
    }
}
