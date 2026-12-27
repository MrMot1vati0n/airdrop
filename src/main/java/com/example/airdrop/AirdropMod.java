package com.example.airdrop;

import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.common.Mod;

@Mod(AirdropMod.ID)
public class AirdropMod {
    public static final String ID = "airdrop";

    public AirdropMod() {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) Airdrops.tick(e.getServer());
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> Airdrops.reset());
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer player) Airdrops.forget(player);
        });
        MinecraftForge.EVENT_BUS.addListener(this::commands);
        // убираем "зависшие" ящики анимации, сохранённые вместе с чанком
        MinecraftForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && e.getEntity().getTags().contains("airdrop")) e.setCanceled(true);
        });
    }

    // /airdrop <уровень> - тест: груз через 15 секунд в 8 блоках от вас
    private void commands(RegisterCommandsEvent e) {
        var root = Commands.literal("airdrop").requires(s -> s.hasPermission(2));
        for (Tier tier : Tier.values()) {
            root.then(Commands.literal(tier.name().toLowerCase(java.util.Locale.ROOT)).executes(c -> {
                var server = c.getSource().getServer();
                var player = c.getSource().getPlayerOrException();
                AirdropData data = Airdrops.data(server);
                if (player.level() != server.overworld() || data.pending != null) return 0;
                int count = data.count;
                Airdrops.announce(server, data, player.blockPosition().offset(8, 0, 0), tier, 15 * 20);
                data.count = count; // тестовые грузы не идут в счёт каждого 5-го и 10-го
                return 1;
            }));
        }
        e.getDispatcher().register(root);
    }
}
