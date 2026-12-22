package io.github.brainage04.mapcomplete;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/** The {@code /mapcomplete config} command. */
final class ConfigCommand {
    private static final String STATUS = "status";
    private static final String NOT_SAVED =
            "This lasts until you close the game: config/mapcomplete.json could not be read or"
                    + " saved. The log says why.";
    private static final String UNREADABLE =
            "config/mapcomplete.json could not be read, so nothing changed. The log says why.";

    private final MapCompleteConfig config;
    private final Consumer<String> reply;
    private final Runnable changed;

    /** {@code changed} runs after every change, so the map is searched with the new settings. */
    ConfigCommand(
            final MapCompleteConfig config, final Consumer<String> reply, final Runnable changed) {
        this.config = config;
        this.reply = reply;
        this.changed = changed;
    }

    <S> LiteralArgumentBuilder<S> build() {
        return this.<S>shown("config", this::showAll)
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
        final Runnable show = () -> this.show(key, get.applyAsInt(this.config.values()));
        return this.<S>shown(key, show)
                .then(
                        RequiredArgumentBuilder.<S, Integer>argument(
                                        "value", IntegerArgumentType.integer(0, max))
                                .executes(
                                        context -> {
                                            set.accept(
                                                    this.config.values(),
                                                    IntegerArgumentType.getInteger(
                                                            context, "value"));
                                            return this.save(show);
                                        }));
    }

    private <S> LiteralArgumentBuilder<S> toggle(
            final String key,
            final Predicate<MapCompleteConfig.Values> get,
            final BiConsumer<MapCompleteConfig.Values, Boolean> set) {
        final Runnable show =
                () -> this.show(key, get.test(this.config.values()) ? "enabled" : "disabled");
        return this.<S>shown(key, show)
                .then(this.set("enable", set, values -> true, show))
                .then(this.set("disable", set, values -> false, show))
                .then(this.set("toggle", set, get.negate(), show));
    }

    private <S> LiteralArgumentBuilder<S> set(
            final String name,
            final BiConsumer<MapCompleteConfig.Values, Boolean> set,
            final Predicate<MapCompleteConfig.Values> value,
            final Runnable show) {
        return MapComplete.action(
                name,
                client -> {
                    set.accept(this.config.values(), value.test(this.config.values()));
                    this.save(show);
                });
    }

    private <S> LiteralArgumentBuilder<S> shown(final String name, final Runnable show) {
        return MapComplete.<S>action(name, client -> show.run())
                .then(MapComplete.action(STATUS, client -> show.run()));
    }

    private void show(final String key, final Object value) {
        this.reply.accept(key + ": " + value);
    }

    private void showAll() {
        final MapCompleteConfig.Values values = this.config.values();
        this.show("gap", values.gap);
        this.show("hud", values.hud ? "enabled" : "disabled");
        this.show("sounds", values.sounds ? "enabled" : "disabled");
        this.show("never_arrived_seconds", values.neverArrivedSeconds);
    }

    private int save(final Runnable show) {
        this.changed.run();
        show.run();
        if (!this.config.save()) {
            this.reply.accept(NOT_SAVED);
        }
        return Command.SINGLE_SUCCESS;
    }

    private void reload() {
        if (this.config.reload()) {
            this.changed.run();
            this.showAll();
        } else {
            this.reply.accept(UNREADABLE);
        }
    }
}
