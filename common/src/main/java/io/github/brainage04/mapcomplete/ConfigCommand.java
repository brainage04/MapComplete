package io.github.brainage04.mapcomplete;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

final class ConfigCommand {
    private static final String STATUS = "status";
    private static final String NOT_SAVED =
            "This lasts until you close the game, because config/mapcomplete.json could not be"
                    + " read or saved. The log says why.";
    private static final String UNREADABLE =
            "config/mapcomplete.json could not be read, so nothing changed. The log says why.";

    private final MapCompleteConfig config;
    private final Consumer<Component> reply;
    private final Runnable changed;

    ConfigCommand(
            final MapCompleteConfig config,
            final Consumer<Component> reply,
            final Runnable changed) {
        this.config = config;
        this.reply = reply;
        this.changed = changed;
    }

    <S> LiteralArgumentBuilder<S> build() {
        return this.<S>shown("config", this::all)
                .then(
                        this.number(
                                "gap",
                                MapCompleteConfig.MAX_GAP,
                                values -> values.gap,
                                (values, gap) -> values.gap = gap))
                .then(this.toggle("hud", values -> values.hud, (values, on) -> values.hud = on))
                .then(
                        this.toggle(
                                "sounds",
                                values -> values.sounds,
                                (values, on) -> values.sounds = on))
                .then(
                        this.number(
                                "never_arrived_seconds",
                                MapCompleteConfig.MAX_NEVER_ARRIVED_SECONDS,
                                values -> values.neverArrivedSeconds,
                                (values, seconds) -> values.neverArrivedSeconds = seconds))
                .then(MapComplete.action("reload", client -> this.reload()));
    }

    private <S> LiteralArgumentBuilder<S> number(
            final String key,
            final int max,
            final ToIntFunction<MapCompleteConfig.Values> get,
            final BiConsumer<MapCompleteConfig.Values, Integer> set) {
        final Supplier<Component> value =
                () -> MapComplete.value(get.applyAsInt(this.config.values()));
        return this.<S>shown(key, () -> line(key, value.get()))
                .then(
                        RequiredArgumentBuilder.<S, Integer>argument(
                                        "value", IntegerArgumentType.integer(0, max))
                                .executes(
                                        context -> {
                                            set.accept(
                                                    this.config.values(),
                                                    IntegerArgumentType.getInteger(
                                                            context, "value"));
                                            return this.save(key, value);
                                        }));
    }

    private <S> LiteralArgumentBuilder<S> toggle(
            final String key,
            final Predicate<MapCompleteConfig.Values> get,
            final BiConsumer<MapCompleteConfig.Values, Boolean> set) {
        final Supplier<Component> shown = () -> MapComplete.onOff(get.test(this.config.values()));
        return this.<S>shown(key, () -> line(key, shown.get()))
                .then(this.set("enable", key, set, values -> true, shown))
                .then(this.set("disable", key, set, values -> false, shown))
                .then(this.set("toggle", key, set, get.negate(), shown));
    }

    private <S> LiteralArgumentBuilder<S> set(
            final String name,
            final String key,
            final BiConsumer<MapCompleteConfig.Values, Boolean> set,
            final Predicate<MapCompleteConfig.Values> value,
            final Supplier<Component> shown) {
        return MapComplete.action(
                name,
                client -> {
                    set.accept(this.config.values(), value.test(this.config.values()));
                    this.save(key, shown);
                });
    }

    private <S> LiteralArgumentBuilder<S> shown(final String name, final Supplier<Component> show) {
        return MapComplete.<S>action(name, client -> this.reply.accept(show.get()))
                .then(MapComplete.action(STATUS, client -> this.reply.accept(show.get())));
    }

    private static MutableComponent name(final String key) {
        return Component.translatable("config." + MapComplete.MOD_ID + "." + key);
    }

    private static Component line(final String key, final Component value) {
        return MapComplete.row(name(key), value);
    }

    private Component all() {
        final MapCompleteConfig.Values values = this.config.values();
        return Component.empty()
                .append(line("gap", MapComplete.value(values.gap)))
                .append("\n")
                .append(line("hud", MapComplete.onOff(values.hud)))
                .append("\n")
                .append(line("sounds", MapComplete.onOff(values.sounds)))
                .append("\n")
                .append(
                        line(
                                "never_arrived_seconds",
                                MapComplete.value(values.neverArrivedSeconds)));
    }

    private int save(final String key, final Supplier<Component> value) {
        this.changed.run();
        final MutableComponent answer =
                name(key)
                        .append(" is now ")
                        .append(value.get())
                        .append(".")
                        .withStyle(ChatFormatting.GREEN);
        if (this.config.save()) {
            this.reply.accept(answer);
        } else {
            this.reply.accept(
                    Component.empty()
                            .append(answer)
                            .append("\n")
                            .append(Component.literal(NOT_SAVED).withStyle(ChatFormatting.RED)));
        }
        return Command.SINGLE_SUCCESS;
    }

    private void reload() {
        if (this.config.reload()) {
            this.changed.run();
            this.reply.accept(this.all());
        } else {
            this.reply.accept(Component.literal(UNREADABLE).withStyle(ChatFormatting.RED));
        }
    }
}
