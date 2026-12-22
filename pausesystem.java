package net.mcreator.yourmodid.recipes; // 1. CHANGE THIS to match your MCreator package

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class CustomRecipeSystem {
    // 2. CHANGE THESE to match your mod ID and recipe type name
    public static final String MODID = "yourmodid";
    public static final String RECIPE_NAME = "fabricating";

    // --- REGISTRATION ---
    public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES =
            DeferredRegister.create(Registries.RECIPE_TYPE, MODID);
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MODID);

    public static final DeferredHolder<RecipeType<?>, RecipeType<CustomRecipe>> TYPE =
            RECIPE_TYPES.register(RECIPE_NAME, () -> new RecipeType<>() {
                @Override
                public String toString() {
                    return MODID + ":" + RECIPE_NAME;
                }
            });

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<CustomRecipe>> SERIALIZER =
            RECIPE_SERIALIZERS.register(RECIPE_NAME, CustomRecipe.Serializer::new);

    // Call CustomRecipeSystem.register(modEventBus); inside your main mod class constructor
    public static void register(IEventBus eventBus) {
        RECIPE_TYPES.register(eventBus);
        RECIPE_SERIALIZERS.register(eventBus);
    }

    // --- HELPER FOR LOCKED MCREATOR PROCEDURES ---
    public static Optional<RecipeHolder<CustomRecipe>> findMatch(Level level, List<ItemStack> inputSlots) {
        if (level == null || level.isClientSide()) return Optional.empty();
        return level.getRecipeManager().getRecipeFor(TYPE.get(), new CustomInput(inputSlots), level);
    }

    // --- RECIPE INPUT WRAPPER ---
    public record CustomInput(List<ItemStack> items) implements RecipeInput {
        @Override
        public ItemStack getItem(int slot) {
            return slot >= 0 && slot < items.size() ? items.get(slot) : ItemStack.EMPTY;
        }

        @Override
        public int size() {
            return items.size();
        }
    }

    // --- RECIPE DEFINITION ---
    public record CustomRecipe(
            List<Ingredient> ingredients,
            ItemStack result,
            int processingTime
    ) implements Recipe<CustomInput> {

        @Override
        public boolean matches(CustomInput input, Level level) {
            if (level.isClientSide()) return false;

            // Collect only non-empty stacks from input slots
            List<ItemStack> nonEmptyInputs = new ArrayList<>();
            for (int i = 0; i < input.size(); i++) {
                ItemStack stack = input.getItem(i);
                if (!stack.isEmpty()) {
                    nonEmptyInputs.add(stack);
                }
            }

            if (nonEmptyInputs.size() != ingredients.size()) return false;

            // Shapeless matching across available items
            boolean[] used = new boolean[nonEmptyInputs.size()];
            for (Ingredient ingredient : ingredients) {
                boolean matched = false;
                for (int i = 0; i < nonEmptyInputs.size(); i++) {
                    if (!used[i] && ingredient.test(nonEmptyInputs.get(i))) {
                        used[i] = true;
                        matched = true;
                        break;
                    }
                }
                if (!matched) return false;
            }
            return true;
        }

        @Override
        public ItemStack assemble(CustomInput input, HolderLookup.Provider registries) {
            return result.copy();
        }

        @Override
        public boolean canCraftInDimensions(int width, int height) {
            return true;
        }

        @Override
        public ItemStack getResultItem(HolderLookup.Provider registries) {
            return result.copy();
        }

        @Override
        public NonNullList<Ingredient> getIngredients() {
            NonNullList<Ingredient> list = NonNullList.create();
            list.addAll(ingredients);
            return list;
        }

        @Override
        public RecipeSerializer<?> getSerializer() {
            return SERIALIZER.get();
        }

        @Override
        public RecipeType<?> getType() {
            return TYPE.get();
        }

        // --- JSON & NETWORK SERIALIZER ---
        public static class Serializer implements RecipeSerializer<CustomRecipe> {
            public static final MapCodec<CustomRecipe> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
                    Ingredient.CODEC_NONEMPTY.listOf().fieldOf("ingredients").forGetter(CustomRecipe::ingredients),
                    ItemStack.STRICT_CODEC.fieldOf("result").forGetter(CustomRecipe::result),
                    Codec.INT.optionalFieldOf("processing_time", 200).forGetter(CustomRecipe::processingTime)
            ).apply(inst, CustomRecipe::new));

            public static final StreamCodec<RegistryFriendlyByteBuf, CustomRecipe> STREAM_CODEC =
                    StreamCodec.composite(
                            Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()), CustomRecipe::ingredients,
                            ItemStack.STREAM_CODEC, CustomRecipe::result,
                            ByteBufCodecs.VAR_INT, CustomRecipe::processingTime,
                            CustomRecipe::new
                    );

            @Override
            public MapCodec<CustomRecipe> codec() {
                return CODEC;
            }

            @Override
            public StreamCodec<RegistryFriendlyByteBuf, CustomRecipe> streamCodec() {
                return STREAM_CODEC;
            }
        }
    }
}
