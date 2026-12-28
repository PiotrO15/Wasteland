package wasteland.common.block.ecostabilizer;

import com.lowdragmc.lowdraglib.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import com.lowdragmc.lowdraglib.gui.texture.ResourceTexture;
import com.lowdragmc.lowdraglib.gui.widget.*;
import com.lowdragmc.mbd2.api.recipe.ingredient.EntityIngredient;
import com.lowdragmc.mbd2.common.gui.recipe.ingredient.entity.EntityPreviewWidget;
import com.lowdragmc.mbd2.common.machine.MBDMachine;
import com.lowdragmc.mbd2.common.machine.definition.config.event.MachineUIEvent;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import wasteland.Wasteland;
import wasteland.common.block.ecostabilizer.task.AnimalEcosystemTask;
import wasteland.common.block.ecostabilizer.task.EcosystemTask;
import wasteland.common.chunk.EcostabilizerEvents;
import wasteland.common.registry.ModRegistries;
import wasteland.compat.ModEmiPlugin;
import wasteland.config.CommonConfig;

import java.text.DecimalFormat;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

public class EcostabilizerScreen {
    private static final ResourceLocation machineId = new ResourceLocation("wasteland", "ecostabilizer");
    private static final ResourceLocation improvedMachineId = new ResourceLocation("wasteland", "improved_ecostabilizer");

    private static final String[][] progressTooltips = {
            {
                "gui.ecostabilizer.rewards.radius.1",
                "gui.ecostabilizer.rewards.animals.ecosystem.critters"
            },
            {
                "gui.ecostabilizer.rewards.radius.2",
                "gui.ecostabilizer.rewards.animals.ecosystem.1"
            },
            {
                "gui.ecostabilizer.rewards.radius.3",
                "gui.ecostabilizer.rewards.animals.ecosystem.2"
            },
            {
                "gui.ecostabilizer.rewards.radius.4",
                "gui.ecostabilizer.rewards.animals.ecosystem.3"
            }
    };

    @SubscribeEvent
    public static void onUI(MachineUIEvent event) {
        MBDMachine machine = event.getMachine();
        if (!machine.getDefinition().id().equals(machineId) && !machine.getDefinition().id().equals(improvedMachineId))
            return;

        Ecosystem ecosystemType = EcostabilizerEvents.getEcosystem(machine);
        int transformationStage = EcostabilizerEvents.getStage(machine);
        if (event.getPlayer() instanceof ServerPlayer serverPlayer) {
            EcostabilizerEvents.grantAdvancements(serverPlayer, ecosystemType, transformationStage);
        }

        int radius = EcostabilizerEvents.getRadius(machine);
        boolean isImproved = machine.getDefinition().id().equals(improvedMachineId);

        RegistryAccess registryAccess;
        if (event.getPlayer().level().isClientSide) {
            if (Minecraft.getInstance().level == null) return;
            registryAccess = Minecraft.getInstance().level.registryAccess();
        } else {
            registryAccess = event.getPlayer().level().registryAccess();
        }

        setupInformationTab(event, radius, transformationStage);
        setupAutomationTab(event, isImproved);

        if (ecosystemType == null) {
            event.getRoot().addWidget(new ImageWidget(-20, 37, 16, 16, () -> IGuiTexture.MISSING_TEXTURE));
            setupMissingEcosystemTab(event);
            return;
        }

        Widget tabWidget = event.getRoot().getFirstWidgetById("tabs");
        if (tabWidget instanceof TabContainer tabs) {
            Holder<EcosystemDefinition> ecosystem = registryAccess
                    .lookupOrThrow(ModRegistries.ECOSYSTEM)
                    .getOrThrow(ResourceKey.create(ModRegistries.ECOSYSTEM, new ResourceLocation(Wasteland.MOD_ID, ecosystemType.getFriendlyName())));

            List<TabButton> stageWidgets = List.of(
                    (TabButton) tabs.getFirstWidgetById("stage_1"),
                    (TabButton) tabs.getFirstWidgetById("stage_2"),
                    (TabButton) tabs.getFirstWidgetById("stage_3"),
                    (TabButton) tabs.getFirstWidgetById("stage_4")
            );

            AtomicInteger computedStage = new AtomicInteger(1);
            stageWidgets.forEach(stage -> {
                int currentStage = computedStage.getAndIncrement();

                if (transformationStage < currentStage) {
                    stage.setOnPressCallback((clickData, aBoolean) -> stage.setPressed(false));
                    event.getRoot().addWidget(new ImageWidget(27 * currentStage - 27, -28, 26, 32, () -> new ResourceTexture("wasteland:textures/gui/locked.png")));
                    return;
                }

                WidgetGroup widgetGroup = tabs.tabs.get(stage);
                DraggableScrollableWidgetGroup scrollableWidgetGroup = (DraggableScrollableWidgetGroup) widgetGroup.getFirstWidgetById("task_group");

                AtomicInteger y = new AtomicInteger();
                ecosystem.get().tasksForStage(currentStage, registryAccess).forEach(task -> {
                    scrollableWidgetGroup.addWidget(createTaskCard(y.get(), event.getMachine().getPos(), task, registryAccess, event.getPlayer().level().isClientSide));
                    y.addAndGet(28);
                });

                ProgressWidget stageProgress = (ProgressWidget) widgetGroup.getFirstWidgetById("stage_progress");
                stageProgress.setProgressSupplier(() -> {
                    var values = ecosystem.get().tasksForStage(currentStage, registryAccess).stream().toList();
                    double total = 0;
                    for (var value : values) {
                        total += value.getProgress(event.getMachine().getPos());
                    }
                    return total / values.size();
                });

                List<Component> rewardLines = Stream.concat(
                        Stream.of(Component.translatable("gui.ecostabilizer.rewards").withStyle(ChatFormatting.YELLOW)),
                        Arrays.stream(progressTooltips[currentStage - 1])
                                .map(s -> (Component) Component.literal("⏵ ").withStyle(ChatFormatting.GOLD)
                                        .append(Component.translatable(s.replace("ecosystem", ecosystemType.getFriendlyName()))
                                                .withStyle(ChatFormatting.WHITE)))
                ).toList();
                stageProgress.appendHoverTooltips(rewardLines);
            });

            int selectedTab = Math.min(transformationStage, stageWidgets.size());
            tabs.switchTag(tabs.tabs.get(stageWidgets.get(selectedTab - 1)));

            if (machine.getDefinition().id().equals(machineId)) {
                event.getRoot().addWidget(new ImageWidget(150, -28, 26, 32, () -> new ResourceTexture("wasteland:textures/gui/locked.png")));

                TabButton tabButton = (TabButton) tabs.getFirstWidgetById("automation");
                tabButton.setOnPressCallback((clickData, aBoolean) -> tabButton.setPressed(false));
            }
        }

        event.getRoot().addWidget(new ImageWidget(-20, 37, 16, 16, () -> new ResourceTexture("wasteland:textures/gui/" + ecosystemType.getFriendlyName() + "_ecosystem.png")));
        setupEcosystemTab(event, ecosystemType);
    }

    private static Component bullet(String key, Object... args) {
        return Component.literal("⏵ ").withStyle(ChatFormatting.GOLD)
                .append(Component.translatable(key, args).withStyle(ChatFormatting.WHITE));
    }

    private static void setupInformationTab(MachineUIEvent event, int radius, int transformationStage) {
        Widget infoTab = event.getRoot().getFirstWidgetById("information_tab");
        if (infoTab == null) return;

        Component stageValue = transformationStage >= 5
                ? Component.translatable("gui.ecostabilizer.info.stage.complete").withStyle(ChatFormatting.GREEN)
                : Component.literal(transformationStage + "/4").withStyle(ChatFormatting.GREEN);

        infoTab.appendHoverTooltips(
                Component.translatable("gui.ecostabilizer.info.title").withStyle(ChatFormatting.YELLOW),
                Component.translatable("gui.ecostabilizer.info.stage", stageValue),
                Component.translatable("gui.ecostabilizer.info.radius", Component.literal(String.valueOf(radius)).withStyle(ChatFormatting.GREEN)),
                Component.empty(),
                bullet("gui.ecostabilizer.info.desc.1"),
                bullet("gui.ecostabilizer.info.desc.2"),
                bullet("gui.ecostabilizer.info.desc.3"),
                bullet("gui.ecostabilizer.info.desc.4")
        );
    }

    private static void setupEcosystemTab(MachineUIEvent event, Ecosystem ecosystemType) {
        Widget ecosystemTab = event.getRoot().getFirstWidgetById("ecosystem_tab");
        if (ecosystemTab == null) return;

        ecosystemTab.appendHoverTooltips(
                Component.translatable("gui.ecostabilizer.ecosystem.title",
                        Component.translatable("ecosystem." + ecosystemType.getFriendlyName()).withStyle(ecosystemType.getColor(), ChatFormatting.BOLD))
                        .withStyle(ChatFormatting.YELLOW),
                bullet("gui.ecostabilizer.ecosystem.desc.1"),
                bullet("gui.ecostabilizer.ecosystem.desc.2"),
                bullet("gui.ecostabilizer.ecosystem.desc.3")
        );
    }

    private static void setupMissingEcosystemTab(MachineUIEvent event) {
        Widget ecosystemTab = event.getRoot().getFirstWidgetById("ecosystem_tab");
        if (ecosystemTab == null) return;

        ecosystemTab.appendHoverTooltips(
                Component.translatable("gui.ecostabilizer.ecosystem.missing.title").withStyle(ChatFormatting.RED),
                bullet("gui.ecostabilizer.ecosystem.missing.desc.1"),
                bullet("gui.ecostabilizer.ecosystem.missing.desc.2"),
                bullet("gui.ecostabilizer.ecosystem.missing.desc.3")
        );
    }

    private static void setupAutomationTab(MachineUIEvent event, boolean isImproved) {
        Widget automationTab = event.getRoot().getFirstWidgetById("automation_tab");
        if (automationTab == null) return;

        Component statusValue = Component.translatable(isImproved
                        ? "gui.ecostabilizer.automation.status.active"
                        : "gui.ecostabilizer.automation.status.locked")
                .withStyle(isImproved ? ChatFormatting.GREEN : ChatFormatting.RED);

        automationTab.appendHoverTooltips(
                Component.translatable("gui.ecostabilizer.automation.title").withStyle(ChatFormatting.YELLOW),
                Component.translatable("gui.ecostabilizer.automation.status", statusValue),
                Component.empty(),
                bullet("gui.ecostabilizer.automation.desc.1"),
                bullet("gui.ecostabilizer.automation.desc.2"),
                bullet("gui.ecostabilizer.automation.desc.3")
        );
    }

    private static WidgetGroup createTaskCard(int y, BlockPos pos, EcosystemTask task, RegistryAccess registryAccess, boolean clientSide) {
        WidgetGroup taskGroup = new WidgetGroup(0, y, 152, 24);
        taskGroup.setBackground(new ResourceTexture("wasteland:textures/gui/task_card.png"));

        ProgressWidget taskProgress = new ProgressWidget(() -> task.getProgress(pos), 23, 15, 125, 4);
        taskProgress.setFillDirection(ProgressTexture.FillDirection.LEFT_TO_RIGHT);
        taskProgress.setProgressTexture(new ProgressTexture(new ResourceTexture("wasteland:textures/gui/small_bar_empty.png"), new ResourceTexture("wasteland:textures/gui/small_bar_filled.png")));
        taskGroup.addWidget(taskProgress);

        if (task instanceof AnimalEcosystemTask animalEcosystemTask)
            taskGroup.addWidget(new EntityPreviewWidget(EntityIngredient.of(animalEcosystemTask.animalGroup(), 1), 3, 3, 16, 16).setShowAmount(false).setDrawHoverOverlay(false));
        else
            taskGroup.addWidget(new ImageWidget(3, 3, 16, 16, task.getIcon(registryAccess)));

        TextTextureWidget progressText = new TextTextureWidget(23, 5, 125, 10);
        progressText.getTextTexture()
                .setDropShadow(false)
                .setColor(0x333333);
        progressText.setText(() -> CommonConfig.INSTANCE.taskProgressPercentage.get() ?
                Component.literal(new DecimalFormat("0.##").format(((double) task.getProgressValue(pos) / task.getGoal()) * 100) + "%%") :
                Component.literal(task.getProgressValue(pos) + "/" + task.getGoal()));
        taskGroup.addWidget(progressText);

        ResourceLocation taskId = registryAccess.registryOrThrow(ModRegistries.ECOSYSTEM_TASK).getKey(task);
        if (taskId == null) return taskGroup;

        if (clientSide) {
            ButtonWidget emiArea = new ButtonWidget(0, 0, 152, 24, IGuiTexture.EMPTY, clickData -> {
                EmiRecipe recipe = EmiApi.getRecipeManager().getRecipe(ModEmiPlugin.toRecipeId(taskId));
                if (recipe != null) {
                    EmiApi.displayRecipe(recipe);
                } else {
                    Wasteland.LOGGER.warn("No recipe! {}", taskId);
                }
            });
            emiArea.appendHoverTooltips(task.getTooltip());
            taskGroup.addWidget(emiArea);
        }

        int shift = 0;
        if (!task.getAnimalSpawners().isEmpty()) {
            ImageWidget taskRewardWidget = new ImageWidget(140, 4, 8, 8, new ResourceTexture("wasteland:textures/gui/task_reward_icon.png"));

            taskRewardWidget.appendHoverTooltips(
                    Component.translatable("gui.ecostabilizer.task.rewards").withStyle(ChatFormatting.YELLOW),
                    Component.literal("⏵ ").withStyle(ChatFormatting.GOLD)
                            .append(Component.translatable("gui.ecostabilizer.task.rewards." + taskId.toLanguageKey())
                                    .withStyle(ChatFormatting.WHITE))
            );

            taskGroup.addWidget(taskRewardWidget);

            shift++;
        }
        if (task.optional()) {
            ImageWidget optionalTaskWidget = new ImageWidget(140 - 10 * shift, 4, 8, 8, new ResourceTexture("wasteland:textures/gui/optional_task_icon.png"));

            optionalTaskWidget.appendHoverTooltips(Component.translatable("gui.ecostabilizer.task.optional"));

            taskGroup.addWidget(optionalTaskWidget);
        }

        return taskGroup;
    }
}
