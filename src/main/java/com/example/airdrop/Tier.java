package com.example.airdrop;

import net.minecraft.ChatFormatting;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent.BossBarColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public enum Tier {
    COMMON("Обычный", ChatFormatting.GRAY, BossBarColor.WHITE),
    EPIC("Эпический", ChatFormatting.LIGHT_PURPLE, BossBarColor.PURPLE),
    LEGENDARY("Легендарный", ChatFormatting.YELLOW, BossBarColor.YELLOW),
    MYTHIC("Мифический", ChatFormatting.RED, BossBarColor.RED);

    public final String title;
    public final ChatFormatting color;

    public final BossBarColor bar;

    Tier(String title, ChatFormatting color, BossBarColor bar) {
        this.bar = bar;
        this.title = title;
        this.color = color;
    }

    public Block block() {
        return ordinal() >= LEGENDARY.ordinal() ? Blocks.CHEST : Blocks.BARREL;
    }

    /** number - порядковый номер аирдропа, начиная с 1. */
    public static Tier roll(int number, RandomSource random) {
        if (number % 10 == 0) return MYTHIC;
        if (number % 5 == 0) return LEGENDARY;
        int r = random.nextInt(100);
        if (r < 60) return COMMON;
        if (r < 85) return EPIC;
        if (r < 95) return LEGENDARY;
        return MYTHIC;
    }
}
