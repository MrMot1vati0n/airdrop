package com.example.airdrop;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/** Всё, что должно переживать перезаход в мир. */
public class AirdropData extends SavedData {
    public static class Landed {
        public final BlockPos pos;
        public final Tier tier;
        public int ticksLeft;

        public Landed(BlockPos pos, Tier tier, int ticksLeft) {
            this.tier = tier;
            this.pos = pos;
            this.ticksLeft = ticksLeft;
        }
    }

    public int count;                 // сколько аирдропов уже было объявлено
    public int timer;                 // тики с прошлого сброса
    public BlockPos pending;           // куда летит объявленный груз
    public Tier pendingTier;
    public int countdown;
    public int total;
    public final List<Landed> landed = new ArrayList<>();

    public static AirdropData load(CompoundTag tag) {
        AirdropData d = new AirdropData();
        d.count = tag.getInt("count");
        d.timer = tag.getInt("timer");
        if (tag.contains("pending")) {
            d.pending = NbtUtils.readBlockPos(tag.getCompound("pending"));
            d.pendingTier = Tier.valueOf(tag.getString("tier"));
            d.countdown = tag.getInt("countdown");
            d.total = tag.contains("total") ? tag.getInt("total") : 3600;
        }
        for (Tag t : tag.getList("landed", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Tier tier = c.contains("tier") ? Tier.valueOf(c.getString("tier")) : Tier.COMMON;
            d.landed.add(new Landed(NbtUtils.readBlockPos(c.getCompound("pos")), tier, c.getInt("left")));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("count", count);
        tag.putInt("timer", timer);
        if (pending != null) {
            tag.put("pending", NbtUtils.writeBlockPos(pending));
            tag.putString("tier", pendingTier.name());
            tag.putInt("countdown", countdown);
            tag.putInt("total", total);
        }
        ListTag list = new ListTag();
        for (Landed l : landed) {
            CompoundTag c = new CompoundTag();
            c.put("pos", NbtUtils.writeBlockPos(l.pos));
            c.putInt("left", l.ticksLeft);
            c.putString("tier", l.tier.name());
            list.add(c);
        }
        tag.put("landed", list);
        return tag;
    }
}
