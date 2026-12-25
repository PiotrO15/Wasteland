package wasteland.config;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

public class CommonConfig {
    public static final CommonConfig INSTANCE;
    public static final ForgeConfigSpec SPEC;

    public final ForgeConfigSpec.IntValue chunkVersion;
    public final ForgeConfigSpec.ConfigValue<String> overworldDimension;
    public final ForgeConfigSpec.BooleanValue taskProgressPercentage;
    public final ForgeConfigSpec.BooleanValue debugLogging;

    private CommonConfig(ForgeConfigSpec.Builder builder) {
        this.chunkVersion = builder.comment("Used to refresh chunk block caches after modpack updates.").defineInRange("chunk_data_version", 1, 1, Integer.MAX_VALUE);
        this.overworldDimension = builder.comment("Overworld dimension identifier. Do not change unless your server has overworld in a different dimension.").define("overworld_id", "minecraft:overworld", CommonConfig::validateDimension);
        this.taskProgressPercentage = builder.comment("If true, the progress of ecosystem tasks will be displayed as a percentage instead of the exact costs.").define("task_progress_percentage", true);
        this.debugLogging = builder.comment("If true, logs detailed ecostabilizer and chunk tracking debug messages.").define("debug_logging", true);
    }

    static {
        Pair<CommonConfig, ForgeConfigSpec> pair = (new ForgeConfigSpec.Builder()).configure(CommonConfig::new);
        INSTANCE = pair.getLeft();
        SPEC = pair.getRight();
    }

    private static boolean validateDimension(final Object obj) {
        return obj instanceof String dimension && ResourceLocation.isValidResourceLocation(dimension);
    }

    public static ResourceLocation getOverworld() {
        return new ResourceLocation(INSTANCE.overworldDimension.get());
    }

    public static boolean isDebugLoggingEnabled() {
        return SPEC.isLoaded() && INSTANCE.debugLogging.get();
    }
}
