package dev.nire9734.epicfightposture.integration;

import com.github.L_Ender.lionfishapi.client.model.tools.*;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Lifecycle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.*;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.multiplayer.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraftforge.registries.ForgeRegistries;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Opt-in offline setupAnim probes. Never attach the level, entities or models to the game. */
final class TargetObservation {
    private static boolean done;
    static void tick() {
        if (done || !Boolean.getBoolean("efpi.integrationClient") || !"1".equals(System.getenv("EFPI_OBSERVE"))) return;
        var mc = Minecraft.getInstance();
        if (mc.screen == null || mc.getOverlay() != null || mc.level != null ||
            yesman.epicfight.api.animation.AnimationManager.getInstance().getAnimations(a -> true).isEmpty()) return;
        done = true;
        try {
            var dir = mc.gameDirectory.toPath().toRealPath();
            if (!dir.toString().contains(File.separator+".efpi-local"+File.separator)) throw new IOException("local only");
            var session = Files.createTempDirectory(dir,"observation-");
            System.out.println("OBSERVE session="+session.getFileName());
            var lookup = VanillaRegistries.createLookup();
            var access = new RegistryAccess.ImmutableRegistryAccess(List.of(
                copy(lookup,Registries.BIOME),copy(lookup,Registries.DAMAGE_TYPE),copy(lookup,Registries.DIMENSION_TYPE))).freeze();
            var listener = new ClientPacketListener(mc,mc.screen,new Connection(PacketFlow.CLIENTBOUND),null,
                new GameProfile(UUID.randomUUID(),"Observer"),null) {
                @Override public RegistryAccess registryAccess() { return access; }
            };
            var data = new ClientLevel.ClientLevelData(Difficulty.NORMAL,false,false);
            try (var level = new ClientLevel(listener,data,Level.OVERWORLD,
                access.registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(BuiltinDimensionTypes.OVERWORLD),
                2,2,mc::getProfiler,mc.levelRenderer,false,0)) {
                for (var name : List.of("Maledictus","Scylla","Ignis","Spider","Vex")) {
                    try { capture(session,level,name); }
                    catch (Exception | LinkageError e) { System.out.println("OBSERVE failed "+name); e.printStackTrace(); }
                }
            }
        } catch (Exception | LinkageError e) { System.out.println("OBSERVE failed initialization"); e.printStackTrace(); }
    }

    private static <T> Registry<T> copy(HolderLookup.Provider provider,ResourceKey<Registry<T>> key) {
        var registry = new MappedRegistry<>(key,Lifecycle.stable());
        provider.lookupOrThrow(key).listElements().forEach(h ->
            registry.register(h.key(),h.value(),Lifecycle.stable()));
        return registry;
    }

    private static EntityModel<?> model(String name) throws Exception {
        var layers = Minecraft.getInstance().getEntityModels();
        if (name.equals("Spider")) return new SpiderModel<>(layers.bakeLayer(ModelLayers.SPIDER));
        if (name.equals("Vex")) return new VexModel(layers.bakeLayer(ModelLayers.VEX));
        var cls = Class.forName("com.github.L_Ender.cataclysm.client.model.entity."+name+"_Model");
        if (AdvancedEntityModel.class.isAssignableFrom(cls))
            return (EntityModel<?>)cls.getConstructor().newInstance();
        var def = (net.minecraft.client.model.geom.builders.LayerDefinition)cls.getMethod("createBodyLayer").invoke(null);
        return (EntityModel<?>)cls.getConstructor(ModelPart.class).newInstance(def.bakeRoot());
    }

    @SuppressWarnings("unchecked")
    private static void capture(Path dir,ClientLevel level,String name) throws Exception {
        String key = name.toLowerCase(Locale.ROOT);
        boolean vanilla = name.equals("Spider") || name.equals("Vex");
        var type = Objects.requireNonNull(ForgeRegistries.ENTITY_TYPES.getValue(
            ResourceLocation.fromNamespaceAndPath(vanilla ? "minecraft" : "cataclysm",key)));
        var path = dir.resolve("observe-"+key+".tsv");
        try (var out = Files.newBufferedWriter(path)) {
            var states = new ArrayList<>(List.of("neutral","look","walk"));
            if (!name.equals("Spider")) states.add("attack");
            if (!vanilla) states.add("variant");
            for (String state : states) {
                var entity = Objects.requireNonNull(type.create(level));
                var model = (EntityModel<Entity>)model(name);
                var cls = entity.getClass();
                boolean attack = state.equals("attack"), variant = state.equals("variant");
                if (name.equals("Maledictus")) cls.getMethod("setWeapon",int.class).invoke(entity,variant ? 1 : 0);
                if (name.equals("Scylla")) cls.getMethod("setEye",boolean.class).invoke(entity,variant);
                if (name.equals("Ignis")) {
                    cls.getMethod("setShowShield",boolean.class).invoke(entity,!variant);
                    if (attack) {
                        var field = cls.getField("SWING_ATTACK");
                        cls.getMethod("setAnimation",field.getType()).invoke(entity,field.get(null));
                    }
                } else if (!vanilla) {
                    String action = !attack ? "idle" : name.equals("Scylla") ? "cross_swing" : "swing";
                    ((AnimationState)cls.getMethod("getAnimationState",String.class).invoke(entity,action)).start(0);
                } else if (entity instanceof net.minecraft.world.entity.monster.Vex vex) {
                    vex.setIsCharging(attack);
                }
                for (int t=0;t<32;t++) {
                    entity.tickCount = t;
                    if (attack && name.equals("Ignis")) cls.getMethod("setAnimationTick",int.class).invoke(entity,t);
                    boolean walk = state.equals("walk");
                    float yaw = state.equals("look") ? 30f*(float)Math.sin(.35*t) : 0;
                    model.setupAnim(entity,walk ? .6f*t : 0,walk ? .9f : 0,t,yaw,0);
                    String prefix = state+"\t"+t+"\t";
                    if (model instanceof HierarchicalModel<?> h) read(out,prefix,"r0",h.root(),true);
                    else read(out,prefix,"r0",((AdvancedEntityModel<?>)model).root(),true);
                }
                System.out.println("OBSERVE "+name+" "+state);
            }
        }
    }

    private static void row(Writer out,String prefix,String id,boolean enabled,boolean draw,float... values) throws IOException {
        out.write(prefix+id+"\t"+enabled+"\t"+draw);
        for (float value : values) {
            if (!Float.isFinite(value)) throw new IOException("invalid transform");
            out.write("\t"+value);
        }
        out.write("\n");
    }

    @SuppressWarnings("unchecked")
    private static void read(Writer out,String prefix,String id,ModelPart part,boolean enabled) throws Exception {
        enabled &= part.visible;
        row(out,prefix,id,enabled,enabled && !part.skipDraw,part.xRot,part.yRot,part.zRot,
            part.x,part.y,part.z,part.xScale,part.yScale,part.zScale);
        var field = ModelPart.class.getDeclaredField("children");
        field.setAccessible(true);
        for (var entry : ((Map<String,ModelPart>)field.get(part)).entrySet()) {
            String key = entry.getKey();
            read(out,prefix,id+"/"+key.length()+":"+key,entry.getValue(),enabled);
        }
    }

    private static void read(Writer out,String prefix,String id,BasicModelPart part,boolean enabled) throws Exception {
        enabled &= part.showModel;
        var box = (AdvancedModelBox)part;
        row(out,prefix,id,enabled,enabled,box.rotateAngleX,box.rotateAngleY,box.rotateAngleZ,
            box.rotationPointX,box.rotationPointY,box.rotationPointZ,box.xScale,box.yScale,box.zScale);
        if (box.childModels != null) {
            int index = 0;
            for (var child : box.childModels) read(out,prefix,id+"/"+index++,child,enabled);
        }
    }
}
