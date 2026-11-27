package ru.masedhelper;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.class_1109;
import net.minecraft.class_124;
import net.minecraft.class_1657;
import net.minecraft.class_2561;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_3417;
import net.minecraft.class_3675;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class MasedHelper implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("masedhelper");

    public static Config cfg;
    public static Detector detector;
    public static final Punisher punisher = new Punisher();
    /** Последние писавшие в чат — для быстрого выбора цели в меню. */
    public static final LinkedList<String> recentNicks = new LinkedList<>();
    public static String target = "";

    private static class_304 radialKey, applyKey;
    private static final List<class_304> customKeys = new ArrayList<>();
    private static final List<Config.CustomBind> activeCustomBinds = new ArrayList<>();
    private static boolean radialOpenedForPress = false;

    @Override
    public void onInitializeClient() {
        reload();
        registerCustomBinds();

        radialKey = KeyBindingHelper.registerKeyBinding(new class_304(
                "key.masedhelper.radial", class_3675.class_307.field_1668, GLFW.GLFW_KEY_R, class_304.class_11900.field_62556));
        applyKey = KeyBindingHelper.registerKeyBinding(new class_304(
                "key.masedhelper.apply", class_3675.class_307.field_1668, GLFW.GLFW_KEY_Y, class_304.class_11900.field_62556));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            punisher.tick(cfg);
            // KeyBinding.isPressed() может сбрасываться Minecraft при открытом Screen.
            // Поэтому для режима «удерживать R» читаем физическое состояние клавиши напрямую.
            boolean radialHeld = GLFW.glfwGetKey(mc.method_22683().method_4490(), GLFW.GLFW_KEY_R) == GLFW.GLFW_PRESS;
            if (radialHeld && !radialOpenedForPress) {
                radialOpenedForPress = true;
                if (mc.field_1755 == null) {
                    String looked = lookedAt(mc);
                    if (looked != null) target = looked;
                    else if (target.isEmpty() && punisher.pending != null) target = punisher.pending.nick();
                    mc.method_1507(new RadialScreen());
                }
            } else if (!radialHeld && radialOpenedForPress) {
                radialOpenedForPress = false;
                if (mc.field_1755 instanceof RadialScreen) mc.method_1507(null);
            }
            while (applyKey.method_1436()) punisher.applyPending(cfg);
            for (int i = 0; i < customKeys.size(); i++) {
                while (customKeys.get(i).method_1436()) runCustomCommand(activeCustomBinds.get(i).command);
            }
        });

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) onChatLine(message.getString());
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) ->
                onChatLine(message.getString()));

        ClientCommandRegistrationCallback.EVENT.register((d, ctx) -> {
        d.register(literal("s").then(argument("nick", StringArgumentType.word())
                .suggests((c, b) -> {
                    for (String n : recentNicks) b.suggest(n);
                    return b.buildFuture();
                })
                .executes(c -> {
                    String n = StringArgumentType.getString(c, "nick");
                    rememberTarget(n);
                    Punisher.send(cfg.tpHereCommand.replace("{nick}", n));
                    say(class_2561.method_43470("[MH] Телепорт к себе: " + n).method_27692(class_124.field_1060));
                    return 1;
                })));
        d.register(literal("mh")
                .executes(c -> {
                    help();
                    return 1;
                })
                .then(literal("reload").executes(c -> {
                    reload();
                    say(class_2561.method_43470("[MH] Конфиг перезагружен").method_27692(class_124.field_1060));
                    return 1;
                }))
                .then(literal("target")
                        .executes(c -> {
                            say(class_2561.method_43470("[MH] Текущая цель: " + (target.isBlank() ? "не выбрана" : target)
                                    + " | Подсказки ника доступны через Tab").method_27692(class_124.field_1075));
                            return 1;
                        })
                        .then(argument("nick", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    for (String n : recentNicks) b.suggest(n);
                                    for (String n : cfg.targetHistory) b.suggest(n);
                                    return b.buildFuture();
                                }).executes(c -> {
                            String n = StringArgumentType.getString(c, "nick");
                            if (!n.matches("[A-Za-z0-9_]{3,16}")) {
                                say(class_2561.method_43470("[MH] Некорректный ник").method_27692(class_124.field_1061));
                                return 0;
                            }
                            target = n;
                            rememberTarget(n);
                            say(class_2561.method_43470("[MH] Цель установлена: " + n).method_27692(class_124.field_1060));
                            return 1;
                        }))
                        .then(literal("clear").executes(c -> {
                            target = "";
                            say(class_2561.method_43470("[MH] Цель очищена").method_27692(class_124.field_1060));
                            return 1;
                        })))
                .then(literal("recent").executes(c -> {
                    if (recentNicks.isEmpty()) {
                        say(class_2561.method_43470("[MH] Недавних игроков пока нет").method_27692(class_124.field_1061));
                    } else {
                        say(class_2561.method_43470("[MH] Недавно писали: " + String.join(", ", recentNicks))
                                .method_27692(class_124.field_1075));
                    }
                    return 1;
                }))
                .then(literal("pending").executes(c -> {
                    Detector.Violation v = punisher.pending;
                    say(class_2561.method_43470(v == null
                            ? "[MH] Нет ожидающего нарушения"
                            : "[MH] Ожидает проверки: " + v.nick() + " | " + v.ruleId()
                              + " | " + v.reason() + " | " + Punisher.cut(v.message()))
                            .method_27692(v == null ? class_124.field_1061 : class_124.field_1075));
                    return 1;
                }))
                .then(literal("history")
                        .executes(c -> { printHistory(10); return 1; })
                        .then(argument("count", StringArgumentType.word()).executes(c -> {
                            int count;
                            try { count = Integer.parseInt(StringArgumentType.getString(c, "count")); }
                            catch (NumberFormatException ex) { count = 10; }
                            printHistory(Math.max(1, Math.min(50, count)));
                            return 1;
                        })))
                .then(literal("quick").executes(c -> {
                    say(class_2561.method_43470("[MH] Быстрые команды: /mh menu | /mh recent | /mh pending | /mh apply")
                            .method_27692(class_124.field_1075));
                    say(class_2561.method_43470("[MH] Модерация: /mh punish <ник> <правило> | /mh ignore <ник> | /mh staff <ник>")
                            .method_27692(class_124.field_1075));
                    say(class_2561.method_43470("[MH] Контроль: /mh mode suggest | /mh queue | /mh history | /mh status")
                            .method_27692(class_124.field_1075));
                    return 1;
                }))
                .then(literal("status").executes(c -> {
                    say(class_2561.method_43470("[MH] Статус: режим=" + cfg.mode
                            + ", цель=" + (target.isBlank() ? "не выбрана" : target)
                            + ", очередь=" + punisher.queued()
                            + ", недавних игроков=" + recentNicks.size()
                            + ", LLM7=" + (cfg.llm7Enabled ? "вкл" : "выкл"))
                            .method_27692(class_124.field_1075));
                    return 1;
                }))
                .then(literal("queue")
                        .executes(c -> {
                            say(class_2561.method_43470("[MH] В очереди авто-наказаний: " + punisher.queued())
                                    .method_27692(class_124.field_1075));
                            return 1;
                        })
                        .then(literal("clear").executes(c -> {
                            int removed = punisher.clearQueue();
                            Punisher.log("QUEUE CLEAR: удалено команд " + removed);
                            say(class_2561.method_43470("[MH] Очередь очищена, удалено: " + removed)
                                    .method_27692(class_124.field_1060));
                            return 1;
                        })))
                .then(literal("rules").executes(c -> {
                    if (cfg.rules == null || cfg.rules.isEmpty()) {
                        say(class_2561.method_43470("[MH] Правила не настроены").method_27692(class_124.field_1061));
                    } else {
                        say(class_2561.method_43470("[MH] Настроенные правила:").method_27692(class_124.field_1075));
                        for (Config.RuleDef rule : cfg.rules) {
                            if (rule == null) continue;
                            say(class_2561.method_43470(rule.id + " — " + rule.type + " "
                                    + (rule.time == null || rule.time.isBlank() ? "навсегда" : rule.time)
                                    + " — " + rule.title).method_27692(class_124.field_1060));
                        }
                    }
                    return 1;
                }))
                .then(literal("lists").executes(c -> {
                    say(class_2561.method_43470("[MH] Игнор: " + (cfg.ignoredNicks.isEmpty() ? "нет" : String.join(", ", cfg.ignoredNicks)))
                            .method_27692(class_124.field_1075));
                    say(class_2561.method_43470("[MH] Персонал: " + (cfg.staffNicks.isEmpty() ? "нет" : String.join(", ", cfg.staffNicks)))
                            .method_27692(class_124.field_1075));
                    say(class_2561.method_43470("[MH] Цели: " + (cfg.targetHistory.isEmpty() ? "нет" : String.join(", ", cfg.targetHistory)))
                            .method_27692(class_124.field_1075));
                    return 1;
                }))
                .then(literal("limit")
                        .then(literal("queue").then(argument("value", StringArgumentType.word()).executes(c -> {
                            int value = parseIntArg(c, "value", -1);
                            if (value < 1 || value > 200) {
                                say(class_2561.method_43470("[MH] Лимит очереди: от 1 до 200")
                                        .method_27692(class_124.field_1061));
                                return 0;
                            }
                            cfg.maxAutoQueue = value; cfg.save();
                            say(class_2561.method_43470("[MH] Лимит очереди установлен: " + value)
                                    .method_27692(class_124.field_1060));
                            return 1;
                        })))
                        .then(literal("recent").then(argument("value", StringArgumentType.word()).executes(c -> {
                            int value = parseIntArg(c, "value", -1);
                            if (value < 4 || value > 50) {
                                say(class_2561.method_43470("[MH] Лимит недавних игроков: от 4 до 50")
                                        .method_27692(class_124.field_1061));
                                return 0;
                            }
                            cfg.recentPlayersLimit = value; cfg.save();
                            say(class_2561.method_43470("[MH] Лимит недавних игроков установлен: " + value)
                                    .method_27692(class_124.field_1060));
                            return 1;
                        })))
                        .then(literal("log").then(argument("value", StringArgumentType.word()).executes(c -> {
                            int value = parseIntArg(c, "value", -1);
                            if (value < 100 || value > 20000) {
                                say(class_2561.method_43470("[MH] Лимит журнала: от 100 до 20000 строк")
                                        .method_27692(class_124.field_1061));
                                return 0;
                            }
                            cfg.logMaxLines = value; cfg.save();
                            say(class_2561.method_43470("[MH] Лимит журнала установлен: " + value)
                                    .method_27692(class_124.field_1060));
                            return 1;
                        }))))
                .then(literal("dedupe").then(argument("seconds", StringArgumentType.word()).executes(c -> {
                    int seconds = parseIntArg(c, "seconds", -1);
                    if (seconds < 0 || seconds > 3600) {
                        say(class_2561.method_43470("[MH] Укажи задержку повторного распознавания от 0 до 3600 секунд")
                                .method_27692(class_124.field_1061));
                        return 0;
                    }
                    cfg.dedupeSec = seconds;
                    cfg.save();
                    say(class_2561.method_43470("[MH] Защита от повторов: " + seconds + " сек.")
                            .method_27692(class_124.field_1060));
                    return 1;
                })))
                .then(literal("llm7").then(argument("state", StringArgumentType.word())
                        .suggests((c, b) -> { b.suggest("on"); b.suggest("off"); return b.buildFuture(); })
                        .executes(c -> {
                            String state = StringArgumentType.getString(c, "state");
                            if (!state.equalsIgnoreCase("on") && !state.equalsIgnoreCase("off")) return 0;
                            cfg.llm7Enabled = state.equalsIgnoreCase("on");
                            cfg.save();
                            say(class_2561.method_43470("[MH] LLM7 " + (cfg.llm7Enabled ? "включён" : "выключен"))
                                    .method_27692(class_124.field_1060));
                            return 1;
                        })))
                .then(literal("stats").executes(c -> { printStats(); return 1; }))
                .then(literal("log").then(literal("search").then(argument("text", StringArgumentType.greedyString())
                        .executes(c -> { searchLog(StringArgumentType.getString(c, "text")); return 1; }))))
                .then(literal("backup").executes(c -> { backupConfig(); return 1; }))
                .then(literal("coords").executes(c -> {
                    class_310 mc = class_310.method_1551();
                    if (mc.field_1724 == null) return 0;
                    String xyz = String.format(Locale.ROOT, "X %.1f Y %.1f Z %.1f",
                            mc.field_1724.method_23317(), mc.field_1724.method_23318(), mc.field_1724.method_23321());
                    say(class_2561.method_43470("[MH] Координаты: " + xyz).method_27692(class_124.field_1060));
                    return 1;
                }))
                .then(literal("alerts").then(argument("state", StringArgumentType.word())
                        .suggests((c, b) -> { b.suggest("on"); b.suggest("off"); return b.buildFuture(); })
                        .executes(c -> {
                            String state = StringArgumentType.getString(c, "state");
                            if (!state.equalsIgnoreCase("on") && !state.equalsIgnoreCase("off")) return 0;
                            cfg.soundAlert = state.equalsIgnoreCase("on");
                            cfg.save();
                            say(class_2561.method_43470("[MH] Звуковые уведомления " +
                                    (cfg.soundAlert ? "включены" : "выключены")).method_27692(class_124.field_1060));
                            return 1;
                        })))
                .then(literal("waypoint")
                        .then(literal("set").then(argument("name", StringArgumentType.word()).executes(c -> {
                            class_310 mc = class_310.method_1551();
                            if (mc.field_1724 == null) return 0;
                            String name = StringArgumentType.getString(c, "name");
                            if (cfg.waypoints == null) cfg.waypoints = new ArrayList<>();
                            cfg.waypoints.removeIf(w -> w.name != null && w.name.equalsIgnoreCase(name));
                            cfg.waypoints.add(new Config.Waypoint(name,
                                    mc.field_1724.method_23317(), mc.field_1724.method_23318(), mc.field_1724.method_23321()));
                            cfg.save();
                            say(class_2561.method_43470("[MH] Точка '" + name + "' сохранена").method_27692(class_124.field_1060));
                            return 1;
                        })))
                        .then(literal("list").executes(c -> {
                            if (cfg.waypoints == null || cfg.waypoints.isEmpty()) {
                                say(class_2561.method_43470("[MH] Сохранённых точек нет").method_27692(class_124.field_1061));
                            } else {
                                for (Config.Waypoint w : cfg.waypoints) {
                                    say(class_2561.method_43470("[MH] " + w.name + ": "
                                            + String.format(Locale.ROOT, "%.1f, %.1f, %.1f", w.x, w.y, w.z))
                                            .method_27692(class_124.field_1075));
                                }
                            }
                            return 1;
                        }))
                        .then(literal("remove").then(argument("name", StringArgumentType.word()).executes(c -> {
                            String name = StringArgumentType.getString(c, "name");
                            boolean removed = cfg.waypoints != null &&
                                    cfg.waypoints.removeIf(w -> w.name != null && w.name.equalsIgnoreCase(name));
                            if (removed) cfg.save();
                            say(class_2561.method_43470(removed ? "[MH] Точка удалена: " + name : "[MH] Точка не найдена: " + name)
                                    .method_27692(removed ? class_124.field_1060 : class_124.field_1061));
                            return removed ? 1 : 0;
                        })))
                        .then(literal("distance").then(argument("name", StringArgumentType.word()).executes(c -> {
                            class_310 mc = class_310.method_1551();
                            if (mc.field_1724 == null || cfg.waypoints == null) return 0;
                            String name = StringArgumentType.getString(c, "name");
                            for (Config.Waypoint w : cfg.waypoints) {
                                if (w.name != null && w.name.equalsIgnoreCase(name)) {
                                    double dx = mc.field_1724.method_23317() - w.x;
                                    double dy = mc.field_1724.method_23318() - w.y;
                                    double dz = mc.field_1724.method_23321() - w.z;
                                    double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                                    say(class_2561.method_43470(String.format(Locale.ROOT,
                                            "[MH] До %s: %.1f блоков (ΔX %.1f, ΔY %.1f, ΔZ %.1f)",
                                            w.name, distance, dx, dy, dz)).method_27692(class_124.field_1060));
                                    return 1;
                                }
                            }
                            say(class_2561.method_43470("[MH] Точка не найдена: " + name).method_27692(class_124.field_1061));
                            return 0;
                        }))))
                .then(literal("note")
                        .then(literal("add").then(argument("text", StringArgumentType.greedyString()).executes(c -> {
                            String note = StringArgumentType.getString(c, "text").trim();
                            if (note.isEmpty()) return 0;
                            if (cfg.moderatorNotes == null) cfg.moderatorNotes = new ArrayList<>();
                            if (cfg.moderatorNotes.size() >= 30) cfg.moderatorNotes.remove(0);
                            cfg.moderatorNotes.add(note);
                            cfg.save();
                            say(class_2561.method_43470("[MH] Заметка сохранена (" + cfg.moderatorNotes.size() + "/30)")
                                    .method_27692(class_124.field_1060));
                            return 1;
                        })))
                        .then(literal("list").executes(c -> {
                            if (cfg.moderatorNotes == null || cfg.moderatorNotes.isEmpty()) {
                                say(class_2561.method_43470("[MH] Заметок нет").method_27692(class_124.field_1061));
                            } else {
                                for (int i = 0; i < cfg.moderatorNotes.size(); i++) {
                                    say(class_2561.method_43470("[MH] " + (i + 1) + ". " + cfg.moderatorNotes.get(i))
                                            .method_27692(class_124.field_1075));
                                }
                            }
                            return 1;
                        }))
                        .then(literal("remove").then(argument("index", StringArgumentType.word()).executes(c -> {
                            int index;
                            try { index = Integer.parseInt(StringArgumentType.getString(c, "index")) - 1; }
                            catch (NumberFormatException ex) { index = -1; }
                            if (cfg.moderatorNotes == null || index < 0 || index >= cfg.moderatorNotes.size()) {
                                say(class_2561.method_43470("[MH] Укажи существующий номер заметки из /mh note list")
                                        .method_27692(class_124.field_1061));
                                return 0;
                            }
                            String removed = cfg.moderatorNotes.remove(index);
                            cfg.save();
                            say(class_2561.method_43470("[MH] Заметка удалена: " + Punisher.cut(removed))
                                    .method_27692(class_124.field_1060));
                            return 1;
                        })))
                        .then(literal("clear").executes(c -> {
                            int count = cfg.moderatorNotes == null ? 0 : cfg.moderatorNotes.size();
                            if (cfg.moderatorNotes != null) cfg.moderatorNotes.clear();
                            cfg.save();
                            say(class_2561.method_43470("[MH] Удалено заметок: " + count).method_27692(class_124.field_1060));
                            return 1;
                        })))
                .then(literal("safe").executes(c -> {
                    setMode("suggest");
                    say(class_2561.method_43470("[MH] Безопасный режим: только подсказки, без автоматической отправки наказаний")
                            .method_27692(class_124.field_1060));
                    return 1;
                }))
                .then(literal("mode").then(argument("m", StringArgumentType.word())
                        .suggests((c, b) -> {
                            b.suggest("off");
                            b.suggest("suggest");
                            b.suggest("auto");
                            return b.buildFuture();
                        })
                        .executes(c -> {
                            setMode(StringArgumentType.getString(c, "m"));
                            return 1;
                        })))
                .then(literal("punish").then(argument("nick", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (String n : recentNicks) b.suggest(n);
                            for (String n : cfg.targetHistory) b.suggest(n);
                            return b.buildFuture();
                        })
                        .then(argument("rule", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    for (Config.RuleDef r : cfg.rules) b.suggest(r.id);
                                    return b.buildFuture();
                                })
                                .executes(c -> {
                                    punisher.punish(cfg, StringArgumentType.getString(c, "nick"),
                                            StringArgumentType.getString(c, "rule"));
                                    return 1;
                                }))))
                .then(literal("ignore").then(argument("nick", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (String n : recentNicks) b.suggest(n);
                            for (String n : cfg.ignoredNicks) b.suggest(n);
                            return b.buildFuture();
                        }).executes(c -> {
                    String n = StringArgumentType.getString(c, "nick");
                    toggle(cfg.ignoredNicks, n, "игнор");
                    return 1;
                })))
                .then(literal("staff").then(argument("nick", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (String n : recentNicks) b.suggest(n);
                            for (String n : cfg.staffNicks) b.suggest(n);
                            return b.buildFuture();
                        }).executes(c -> {
                    String n = StringArgumentType.getString(c, "nick");
                    toggle(cfg.staffNicks, n, "персонал");
                    return 1;
                })))
                .then(literal("test").then(argument("text", StringArgumentType.greedyString()).executes(c -> {
                    Detector.Violation v = detector.test(StringArgumentType.getString(c, "text"));
                    say(class_2561.method_43470(v == null ? "[MH] Нарушений не найдено"
                                    : "[MH] Нарушение " + v.ruleId() + " (" + v.reason() + ")")
                            .method_27692(v == null ? class_124.field_1060 : class_124.field_1061));
                    return 1;
                })))
                .then(literal("apply").executes(c -> {
                    punisher.applyPending(cfg);
                    return 1;
                }))
                .then(literal("menu").executes(c -> {
                    class_310 mc = class_310.method_1551();
                    mc.execute(() -> mc.method_1507(new RadialScreen()));
                    return 1;
                }))
                .then(literal("run").then(argument("name", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (Config.CustomCommand cmd : cfg.customCommands) b.suggest(cmd.name);
                            return b.buildFuture();
                        })
                        .executes(c -> {
                            String name = StringArgumentType.getString(c, "name");
                            Config.CustomCommand found = findCustomCommand(name);
                            if (found == null) say(class_2561.method_43470("[MH] Неизвестная команда: " + name).method_27692(class_124.field_1061));
                            else runCustomCommand(found.command);
                            return 1;
                        })))
        );
        });
        LOG.info("MasedWorld Helper загружен");
    }

    private static void printStats() {
        try {
            java.nio.file.Path file = Config.dir().resolve("log.txt");
            if (!java.nio.file.Files.exists(file)) {
                say(class_2561.method_43470("[MH] Статистика пока отсутствует — журнал пуст")
                        .method_27692(class_124.field_1061));
                return;
            }
            java.util.List<String> lines = java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8);
            long detected = lines.stream().filter(x -> x.contains("DETECT ")).count();
            long punished = lines.stream().filter(x -> x.contains("PUNISH ")).count();
            long automatic = lines.stream().filter(x -> x.contains("AUTO -> ")).count();
            long queueFull = lines.stream().filter(x -> x.contains("AUTO QUEUE FULL")).count();
            say(class_2561.method_43470("[MH] Статистика журнала: записей=" + lines.size()
                    + ", обнаружено=" + detected + ", ручных наказаний=" + punished
                    + ", авто-команд=" + automatic + ", пропусков из-за очереди=" + queueFull)
                    .method_27692(class_124.field_1075));
        } catch (Exception e) {
            say(class_2561.method_43470("[MH] Не удалось собрать статистику: " + e.getMessage())
                    .method_27692(class_124.field_1061));
        }
    }

    private static void searchLog(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) return;
        try {
            java.nio.file.Path file = Config.dir().resolve("log.txt");
            if (!java.nio.file.Files.exists(file)) {
                say(class_2561.method_43470("[MH] Журнал пока пуст").method_27692(class_124.field_1061));
                return;
            }
            java.util.List<String> lines = java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8);
            java.util.List<String> matches = new java.util.ArrayList<>();
            for (String line : lines) if (line.toLowerCase(Locale.ROOT).contains(needle)) matches.add(line);
            int from = Math.max(0, matches.size() - 10);
            say(class_2561.method_43470("[MH] Найдено совпадений: " + matches.size() + " (показаны последние 10)")
                    .method_27692(class_124.field_1075));
            for (int i = from; i < matches.size(); i++)
                say(class_2561.method_43470(matches.get(i)).method_27692(class_124.field_1060));
        } catch (Exception e) {
            say(class_2561.method_43470("[MH] Ошибка поиска в журнале: " + e.getMessage())
                    .method_27692(class_124.field_1061));
        }
    }

    private static void backupConfig() {
        try {
            java.nio.file.Path source = Config.file();
            if (!java.nio.file.Files.exists(source)) {
                say(class_2561.method_43470("[MH] Файл конфигурации ещё не создан").method_27692(class_124.field_1061));
                return;
            }
            String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            java.nio.file.Path destination = Config.dir().resolve("config-backup-" + stamp + ".json");
            java.nio.file.Files.copy(source, destination, java.nio.file.StandardCopyOption.COPY_ATTRIBUTES);
            say(class_2561.method_43470("[MH] Резервная копия создана: " + destination.getFileName())
                    .method_27692(class_124.field_1060));
        } catch (Exception e) {
            say(class_2561.method_43470("[MH] Не удалось создать копию: " + e.getMessage())
                    .method_27692(class_124.field_1061));
        }
    }

    private static int parseIntArg(com.mojang.brigadier.context.CommandContext<?> context, String name, int fallback) {
        try { return Integer.parseInt(StringArgumentType.getString(context, name)); }
        catch (Exception ignored) { return fallback; }
    }

    private static void printHistory(int requested) {
        try {
            java.nio.file.Path logFile = Config.dir().resolve("log.txt");
            if (!java.nio.file.Files.exists(logFile)) {
                say(class_2561.method_43470("[MH] История пока пуста").method_27692(class_124.field_1061));
                return;
            }
            java.util.List<String> lines = java.nio.file.Files.readAllLines(logFile, java.nio.charset.StandardCharsets.UTF_8);
            int count = Math.max(1, Math.min(50, requested));
            int from = Math.max(0, lines.size() - count);
            say(class_2561.method_43470("[MH] Последние записи журнала (" + (lines.size() - from) + "):")
                    .method_27692(class_124.field_1075));
            for (int i = from; i < lines.size(); i++)
                say(class_2561.method_43470(lines.get(i)).method_27692(class_124.field_1060));
        } catch (Exception e) {
            say(class_2561.method_43470("[MH] Не удалось прочитать журнал: " + e.getMessage())
                    .method_27692(class_124.field_1061));
        }
    }

    private static void registerCustomBinds() {
        customKeys.clear();
        activeCustomBinds.clear();
        for (Config.CustomBind bind : cfg.customBinds) {
            if (bind == null || bind.keyCode <= 0 || bind.command == null || bind.command.isBlank()) continue;
            String id = (bind.name == null || bind.name.isBlank()) ? "custom" : bind.name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_");
            customKeys.add(KeyBindingHelper.registerKeyBinding(new class_304(
                    "key.masedhelper.custom." + id, class_3675.class_307.field_1668,
                    bind.keyCode, class_304.class_11900.field_62556)));
            activeCustomBinds.add(bind);
        }
    }

    private static Config.CustomCommand findCustomCommand(String name) {
        if (cfg.customCommands == null) return null;
        for (Config.CustomCommand cmd : cfg.customCommands)
            if (cmd != null && cmd.name != null && cmd.name.equalsIgnoreCase(name)) return cmd;
        return null;
    }

    private static void runCustomCommand(String template) {
        if (template == null || template.isBlank()) return;
        String command = template.replace("{nick}", target == null ? "" : target).trim();
        if (command.startsWith("/")) command = command.substring(1);
        if (!command.isBlank()) Punisher.send(command);
    }

    public static void reload() {
        cfg = Config.load();
        detector = new Detector(cfg);
    }

    private static void help() {
        say(class_2561.method_43470("""
                [MasedWorld Helper]
                R — круговое меню, Y — наказать за последнее нарушение
                /mh mode off|suggest|auto — режим слежения (сейчас: %s)
                /mh punish <ник> <правило> — наказать по правилу
                /mh ignore <ник> — вкл/выкл игнор игрока
                /mh staff <ник> — вкл/выкл ник как персонал (для 6.2)
                /s <ник> — телепортировать игрока к себе
                /mh test <текст> — проверить фразу детектором
                /mh target [ник]|clear — цель (Tab подсказывает недавних игроков)
                /mh quick — краткая шпаргалка по частым командам
                /mh recent — последние игроки из чата
                /mh pending — показать ожидающее нарушение
                /mh history [кол-во] — последние записи журнала (до 50)
                /mh status — сводка текущего состояния
                /mh queue [clear] — очередь авто-наказаний
                /mh rules — список настроенных правил
                /mh lists — списки игнора, персонала и целей
                /mh limit queue|recent|log <число> — лимиты очереди, игроков и журнала
                /mh dedupe <0-3600> — интервал защиты от повторного распознавания
                /mh llm7 on|off — включить/выключить ИИ-фильтр
                /mh stats — статистика обнаружений и наказаний
                /mh log search <текст> — поиск по журналу
                /mh backup — резервная копия конфигурации
                /mh coords — показать координаты
                /mh alerts on|off — звуковые уведомления
                /mh safe — безопасный режим (только подсказки)
                /mh waypoint set|list|remove|distance — координатные точки
                /mh note add|list|remove <номер>|clear — личные заметки модератора
                /mh reload — перечитать config/masedhelper/config.json""".formatted(cfg.mode))
                .method_27692(class_124.field_1075));
    }

    public static void setMode(String m) {
        m = m.toUpperCase(Locale.ROOT);
        if (!m.equals("OFF") && !m.equals("SUGGEST") && !m.equals("AUTO")) {
            say(class_2561.method_43470("[MH] Режимы: off, suggest, auto").method_27692(class_124.field_1061));
            return;
        }
        cfg.mode = m;
        cfg.save();
        say(class_2561.method_43470("[MH] Режим: " + modeName(m)).method_27692(class_124.field_1060));
    }

    public static String modeName(String m) {
        return switch (m.toUpperCase(Locale.ROOT)) {
            case "OFF" -> "выключен";
            case "AUTO" -> "АВТО-наказание";
            default -> "подсказки";
        };
    }

    private static void toggle(List<String> list, String nick, String what) {
        if (nick == null || !nick.matches("[A-Za-z0-9_]{3,16}")) {
            say(class_2561.method_43470("[MH] Некорректный ник игрока").method_27692(class_124.field_1061));
            return;
        }
        boolean removed = list.removeIf(s -> s.equalsIgnoreCase(nick));
        if (!removed) list.add(nick);
        cfg.save();
        detector = new Detector(cfg);
        say(class_2561.method_43470("[MH] " + nick + (removed ? " убран из списка: " : " добавлен в список: ") + what)
                .method_27692(class_124.field_1054));
    }

    private static void onChatLine(String line) {
        if (line.startsWith("[MH]") || line.startsWith("[MasedWorld Helper]")) return;
        Detector.Parsed p = detector.parse(line);
        if (p == null) return;
        class_310 mc = class_310.method_1551();
        String self = mc.field_1724 != null ? mc.field_1724.method_5477().getString() : "";

        recentNicks.removeIf(n -> n.equalsIgnoreCase(p.nick()));
        recentNicks.addFirst(p.nick());
        while (recentNicks.size() > Math.max(4, Math.min(50, cfg.recentPlayersLimit))) recentNicks.removeLast();

        if ("OFF".equalsIgnoreCase(cfg.mode)) return;
        if (p.nick().equalsIgnoreCase(self)) return;
        for (String n : cfg.ignoredNicks) if (n.equalsIgnoreCase(p.nick())) return;
        for (String n : cfg.staffNicks) if (n.equalsIgnoreCase(p.nick())) return;

        Detector.Violation v = detector.check(p.nick(), p.msg());
        if (v == null) return;

        // оскорбление игрока (6.1) дополнительно проверяет ИИ: «ты ...» наказываем, «я ...» нет
        if (cfg.llm7Enabled && v.ruleId().equals("6.1") && !v.reason().startsWith("угроза")) {
            final Detector.Violation viol = v;
            Llm7.isDirectedInsult(cfg, p.msg()).thenAccept(directed -> {
                if (Boolean.FALSE.equals(directed)) {
                    Punisher.log("LLM7 SKIP " + viol.nick() + ": " + viol.message());
                    return;
                }
                class_310.method_1551().execute(() -> punisher.onViolation(cfg, viol));
            });
        } else {
            punisher.onViolation(cfg, v);
        }
    }

    /** Запоминает цель в список «предыдущих целей». */
    public static void rememberTarget(String nick) {
        if (nick == null || !nick.matches("[A-Za-z0-9_]{3,16}")) return;
        if (cfg.targetHistory == null) cfg.targetHistory = new ArrayList<>();
        if (!cfg.targetHistory.isEmpty() && cfg.targetHistory.get(0).equalsIgnoreCase(nick)) return;
        cfg.targetHistory.removeIf(n -> n.equalsIgnoreCase(nick));
        cfg.targetHistory.add(0, nick);
        while (cfg.targetHistory.size() > 10) cfg.targetHistory.remove(cfg.targetHistory.size() - 1);
        cfg.save();
    }

    private static String lookedAt(class_310 mc) {
        if (mc.field_1692 instanceof class_1657 pl && pl != mc.field_1724) return pl.method_5477().getString();
        return null;
    }

    public static List<String> targets() {
        // Сводим недавних собеседников и ранее выбранные цели в один список без дублей.
        List<String> out = new ArrayList<>();
        for (String nick : recentNicks) if (nick != null && !nick.isBlank()
                && out.stream().noneMatch(n -> n.equalsIgnoreCase(nick))) out.add(nick);
        if (cfg != null && cfg.targetHistory != null) {
            for (String nick : cfg.targetHistory) if (nick != null && !nick.isBlank()
                    && out.stream().noneMatch(n -> n.equalsIgnoreCase(nick))) out.add(nick);
        }
        return out;
    }

    public static void say(class_2561 c) {
        class_310 mc = class_310.method_1551();
        mc.execute(() -> mc.field_1705.method_1743().method_1812(c));
    }

    public static void ping(Config cfg) {
        if (!cfg.soundAlert) return;
        class_310 mc = class_310.method_1551();
        mc.execute(() -> mc.method_1483().method_4873(class_1109.method_47978(class_3417.field_14622, 1.6f)));
    }
}
