package dev.theycreeper.partyLib.commands;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.partyLib.PartyLib;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class MakePartyCommand implements CommandExecutor {

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player p)) return false;
        List<String> sanitizedArgs = CommandUtils.getSanitizedArgsList(args);
        if (sanitizedArgs.size() != 1) return false;

        int playerNumber;
        try {
            playerNumber = Integer.parseInt(sanitizedArgs.getFirst());
        } catch (NumberFormatException e) {
            return false;
        }
        if (playerNumber < 0) return false;

        Bukkit.getScheduler().runTask(PartyLib.getInstance(), () -> {
            for (int i = 1; i <= playerNumber; i++) {
                p.performCommand("fp spawn");
            }
            Bukkit.getScheduler().runTaskLater(MurderMystery.getInstance(), () -> {
                for (int i = 1; i <= playerNumber; i++) {
                    p.performCommand("p " + p.getName() + "_" + i);
                }
                Bukkit.getScheduler().runTaskLater(MurderMystery.getInstance(), () -> {
                    for (int i = 1; i <= playerNumber; i++) {
                        p.performCommand("fp cmd " + p.getName() + "_" + i + " p accept " + p.getName());
                    }
                    p.sendMessage("Spawned stuff");
                }, 20L);
            }, 20L);
        });
        return true;
    }
}
