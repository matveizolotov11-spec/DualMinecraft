package ru.thehunter;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayerEvents;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import static net.minecraft.server.command.CommandManager.literal;

public class TheHunterMod implements ModInitializer {
    private static final Map<UUID,Integer> STAGES = new ConcurrentHashMap<>();
    private static final Map<UUID,UUID> HUNTERS = new ConcurrentHashMap<>();
    private static final Map<UUID,UUID> STRANGERS = new ConcurrentHashMap<>();
    private static final String[] TASKS = {
        "Построй убежище: поставь кровать и сундук рядом.",
        "Собери 16 блоков древесины.",
        "Незнакомец исчез. Доживи до ночи.",
        "ОХОТНИК ВЫШЕЛ НА ОХОТУ! Переживи ночь или убей его.",
        "Подготовься: собери 3 железных слитка и 1 алмаз.",
        "ФИНАЛЬНАЯ БИТВА! Убей Охотника.",
        "КОНЕЦ. Ты прошёл THE HUNTER: Последняя ночь."
    };

    @Override public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) ->
            dispatcher.register(literal("hunter")
                .then(literal("start").executes(ctx -> {
                    ServerPlayerEntity p=ctx.getSource().getPlayerOrThrow();
                    STAGES.put(p.getUuid(),0); HUNTERS.remove(p.getUuid());
                    p.sendMessage(Text.literal("§4§lTHE HUNTER §7— история начинается..."),false);
                    objective(p,0); return 1;
                }))
                .then(literal("reset").executes(ctx -> {
                    ServerPlayerEntity p=ctx.getSource().getPlayerOrThrow();
                    STAGES.put(p.getUuid(),0); HUNTERS.remove(p.getUuid()); STRANGERS.remove(p.getUuid());
                    objective(p,0); return 1;
                }))
                .then(literal("status").executes(ctx -> {
                    ServerPlayerEntity p=ctx.getSource().getPlayerOrThrow();
                    objective(p,STAGES.getOrDefault(p.getUuid(),-1)); return 1;
                }))
            ));
        ServerTickEvents.END_SERVER_TICK.register(TheHunterMod::tick);
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            int previous = STAGES.getOrDefault(oldPlayer.getUuid(), -1);
            if (previous == 3 || previous == 5) {
                STAGES.put(newPlayer.getUuid(), 4);
                ServerWorld world = (ServerWorld) newPlayer.getWorld();
                buildCellar(world, newPlayer.getBlockPos());
                newPlayer.sendMessage(Text.literal("§4Ты очнулся в подвале Охотника..."), false);
                newPlayer.sendMessage(Text.literal("§eНайди выход. Затем подготовься к последней встрече."), false);
                objective(newPlayer, 4);
            }
        });
    }

    private static void objective(ServerPlayerEntity p,int s) {
        if(s>=0 && s<TASKS.length) p.sendMessage(Text.literal("§6§l[ЗАДАНИЕ] §f"+TASKS[s]),true);
    }
    private static int count(ServerPlayerEntity p, Item item) {
        int n=0; for(ItemStack st:p.getInventory().main) if(st.isOf(item)) n+=st.getCount(); return n;
    }
    private static int logs(ServerPlayerEntity p) {
        int n=0; for(ItemStack st:p.getInventory().main) if(st.isIn(ItemTags.LOGS)) n+=st.getCount(); return n;
    }
    private static boolean night(ServerWorld w) {
        long t=Math.floorMod(w.getTimeOfDay(),24000L); return t>=13000 && t<=23000;
    }
    private static boolean shelter(ServerWorld w, BlockPos c) {
        boolean bed=false,chest=false;
        for(BlockPos p:BlockPos.iterate(c.add(-8,-4,-8),c.add(8,4,8))) {
            var b=w.getBlockState(p).getBlock();
            if(b==Blocks.RED_BED || b==Blocks.WHITE_BED || b==Blocks.BLACK_BED || b==Blocks.BLUE_BED || b==Blocks.GREEN_BED || b==Blocks.BROWN_BED || b==Blocks.YELLOW_BED || b==Blocks.ORANGE_BED || b==Blocks.PURPLE_BED || b==Blocks.CYAN_BED || b==Blocks.LIGHT_BLUE_BED || b==Blocks.LIGHT_GRAY_BED || b==Blocks.GRAY_BED || b==Blocks.PINK_BED || b==Blocks.LIME_BED || b==Blocks.MAGENTA_BED) bed=true;
            if(b==Blocks.CHEST || b==Blocks.TRAPPED_CHEST) chest=true;
            if(bed&&chest) return true;
        } return false;
    }
    private static Entity find(ServerWorld w, UUID id) { return id==null?null:w.getEntity(id); }
    private static void tick(MinecraftServer server) {
        for(ServerPlayerEntity p:server.getPlayerManager().getPlayerList()) {
            int s=STAGES.getOrDefault(p.getUuid(),-1);
            if(s<0 || s>=6 || !(p.getWorld() instanceof ServerWorld w)) continue;
            if(s==0 && shelter(w,p.getBlockPos())) {
                VillagerEntity v=net.minecraft.entity.EntityType.VILLAGER.create(w,SpawnReason.EVENT);
                if(v!=null){v.refreshPositionAndAngles(p.getBlockPos().offset(p.getHorizontalFacing().getOpposite(),4),0,0);v.setCustomName(Text.literal("§eНезнакомец"));v.setCustomNameVisible(true);v.setPersistent();w.spawnEntity(v);STRANGERS.put(p.getUuid(),v.getUuid());}
                STAGES.put(p.getUuid(),1); p.sendMessage(Text.literal("§eНезнакомец: §f«Неплохо. Собери немного древесины.»"),false); objective(p,1);
            } else if(s==1 && logs(p)>=16) {
                Entity stranger=find(w,STRANGERS.get(p.getUuid())); if(stranger!=null) stranger.discard();
                STRANGERS.remove(p.getUuid()); STAGES.put(p.getUuid(),2); objective(p,2);
            } else if(s==2 && night(w)) {
                ZombieEntity z=spawn(w,p,false); if(z!=null){HUNTERS.put(p.getUuid(),z.getUuid());STAGES.put(p.getUuid(),3);p.sendMessage(Text.literal("§4§lОН БОЛЬШЕ НЕ ПРИТВОРЯЕТСЯ!"),false);objective(p,3);}
            } else if(s==3) {
                Entity z=find(w,HUNTERS.get(p.getUuid()));
                if(z==null || !z.isAlive()){HUNTERS.remove(p.getUuid());STAGES.put(p.getUuid(),4);p.sendMessage(Text.literal("§aТы пережил охоту. Подготовься к последней встрече."),false);objective(p,4);}
            } else if(s==4 && count(p,Items.IRON_INGOT)>=3 && count(p,Items.DIAMOND)>=1) {
                ZombieEntity z=spawn(w,p,true); if(z!=null){HUNTERS.put(p.getUuid(),z.getUuid());STAGES.put(p.getUuid(),5);p.sendMessage(Text.literal("§4Охотник: §f«Пора заканчивать.»"),false);objective(p,5);}
            } else if(s==5) {
                Entity z=find(w,HUNTERS.get(p.getUuid()));
                if(z==null || !z.isAlive()){HUNTERS.remove(p.getUuid());STAGES.put(p.getUuid(),6);p.sendMessage(Text.literal("§6§lКОНЕЦ — ТЫ ПОБЕДИЛ ОХОТНИКА!"),false);objective(p,6);}
            }
            if(p.age%100==0) objective(p,STAGES.getOrDefault(p.getUuid(),-1));
        }
    }
    private static void buildCellar(ServerWorld world, BlockPos center) {
        // Compact cell and escape corridor created around the respawn point.
        for (int x=-4; x<=4; x++) for (int z=-4; z<=4; z++) {
            for (int y=-1; y<=4; y++) {
                BlockPos pos=center.add(x,y,z);
                boolean edge=Math.abs(x)==4 || Math.abs(z)==4 || y==-1 || y==4;
                if (edge) {
                    boolean barredExit = x==4 && z==0 && (y==1 || y==2);
                    world.setBlockState(pos, barredExit ? Blocks.IRON_BARS.getDefaultState() : Blocks.DEEPSLATE_BRICKS.getDefaultState());
                } else {
                    world.setBlockState(pos, Blocks.AIR.getDefaultState());
                }
            }
        }
        for (int x=5; x<=9; x++) for (int y=0; y<=2; y++) for (int z=-1; z<=1; z++) {
            BlockPos pos=center.add(x,y,z);
            boolean shell=(y==0 || y==2 || Math.abs(z)==1);
            world.setBlockState(pos, shell ? Blocks.DEEPSLATE_BRICKS.getDefaultState() : Blocks.AIR.getDefaultState());
        }
        world.setBlockState(center.add(4,1,0), Blocks.AIR.getDefaultState());
        world.setBlockState(center.add(4,2,0), Blocks.AIR.getDefaultState());
    }

    private static ZombieEntity spawn(ServerWorld w,ServerPlayerEntity p,boolean boss) {
        ZombieEntity z=net.minecraft.entity.EntityType.ZOMBIE.create(w,SpawnReason.EVENT); if(z==null)return null;
        z.refreshPositionAndAngles(p.getBlockPos().offset(p.getHorizontalFacing().getOpposite(),boss?7:12),0,0);
        z.setCustomName(Text.literal(boss?"§4§lОХОТНИК — ФИНАЛ":"§4§lОХОТНИК")); z.setCustomNameVisible(true); z.setPersistent(); z.setTarget(p);
        if(boss) z.setHealth(z.getMaxHealth()*2.5f);
        w.spawnEntity(z); return z;
    }
}
