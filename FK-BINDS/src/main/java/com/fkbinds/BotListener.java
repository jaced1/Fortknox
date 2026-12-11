
package com.fkbinds;

import net.dv8tion.jda.api.*;
import net.dv8tion.jda.api.entities.*;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.*;
import net.dv8tion.jda.api.interactions.commands.build.*;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.Permission;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

public class BotListener extends ListenerAdapter {

    private final Database db;
    private final RobloxApi roblox;

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor();

    private final SecureRandom random = new SecureRandom();

    public BotListener(Database db, RobloxApi roblox) {
        this.db = db;
        this.roblox = roblox;
    }

    public void registerCommands(JDA jda) {
        List<CommandData> commands = new ArrayList<>();

        commands.add(Commands.slash(
                "bindgroup",
                "Bind Roblox group ranks to Discord roles"
        ).addOption(
                OptionType.STRING, "groupid",
                "Roblox group ID", true
        ).setDefaultPermissions(
                DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER)
        ));

        commands.add(Commands.slash(
                "unbindgroup",
                "Remove a Roblox group binding"
        ).addOption(
                OptionType.STRING, "groupid",
                "Roblox group ID", true
        ).setDefaultPermissions(
                DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER)
        ));

        commands.add(Commands.slash(
                "bindings",
                "Show this server's group bindings"
        ));

        commands.add(Commands.slash(
                "verify",
                "Start Roblox account verification"
        ).addOption(
                OptionType.STRING, "username",
                "Your Roblox username", true
        ));

        commands.add(Commands.slash(
                "verifyconfirm",
                "Confirm your Roblox profile verification code"
        ));

        commands.add(Commands.slash(
                "sync",
                "Synchronize your Discord roles"
        ));

        commands.add(Commands.slash(
                "update",
                "Update your Roblox rank and Discord roles"
        ));

        commands.add(Commands.slash(
                "whois",
                "Show a member's linked Roblox account"
        ).addOption(
                OptionType.USER, "user",
                "Discord member", true
        ));

        jda.updateCommands().addCommands(commands).queue();
    }

    public void startAutomaticSync(JDA jda) {
        scheduler.scheduleAtFixedRate(() -> {
            for (Guild guild : jda.getGuilds()) {
                try {
                    for (Database.VerifiedMember member : db.allVerified()) {
                        if (guild.getMemberById(member.discordId()) != null) {
                            syncMember(
                                    guild,
                                    member.discordId(),
                                    member.robloxId()
                            );
                        }
                    }
                } catch (Exception e) {
                    System.err.println(
                            "FK BINDS sync error: " + e.getMessage()
                    );
                }
            }
        }, 1, 5, TimeUnit.MINUTES);
    }

    @Override
    public void onSlashCommandInteraction(
            SlashCommandInteractionEvent event
    ) {
        if (event.getGuild() == null) {
            event.reply("Use FK BINDS commands inside a Discord server.")
                    .setEphemeral(true).queue();
            return;
        }

        try {
            switch (event.getName()) {
                case "bindgroup" -> bindGroup(event);
                case "unbindgroup" -> unbindGroup(event);
                case "bindings" -> showBindings(event);
                case "verify" -> startVerify(event);
                case "verifyconfirm" -> confirmVerify(event);
                case "sync" -> syncCommand(event);
                case "update" -> syncCommand(event);
                case "whois" -> whois(event);

                default -> event.reply("Unknown FK BINDS command.")
                        .setEphemeral(true).queue();
            }
        } catch (Exception e) {
            event.reply("FK BINDS error: " + safe(e.getMessage()))
                    .setEphemeral(true).queue();
        }
    }

    private void bindGroup(SlashCommandInteractionEvent e)
            throws Exception {

        String groupId = e.getOption("groupid")
                .getAsString().trim();

        if (!groupId.matches("\\d{1,20}")) {
            e.reply("Enter a valid numeric Roblox group ID.")
                    .setEphemeral(true).queue();
            return;
        }

        e.deferReply(true).queue();

        String groupName = roblox.groupName(groupId);
        List<RobloxApi.GroupRole> ranks =
                roblox.groupRoles(groupId);

        Map<String, Role> discordRoles = new HashMap<>();

        for (Role role : e.getGuild().getRoles()) {
            discordRoles.put(
                    role.getName().trim().toLowerCase(Locale.ROOT),
                    role
            );
        }

        Map<Long, String> matched = new HashMap<>();
        int count = 0;

        for (RobloxApi.GroupRole rank : ranks) {
            Role role = discordRoles.get(
                    rank.name().trim().toLowerCase(Locale.ROOT)
            );

            if (role != null) {
                matched.put(rank.id(), role.getId());
                count++;
            }
        }

        db.saveGroup(
                e.getGuild().getId(),
                groupId,
                groupName,
                ranks,
                matched
        );

        e.getHook().sendMessage(
                "**FK BINDS — Group connected!**\n" +
                "Group: **" + groupName + "**\n" +
                "Matched ranks: **" + count + "** of **" +
                ranks.size() + "**\n" +
                "Use `/bindings` to see the role connections."
        ).queue();
    }

    private void unbindGroup(SlashCommandInteractionEvent e)
            throws Exception {

        String groupId = e.getOption("groupid")
                .getAsString().trim();

        db.unbind(e.getGuild().getId(), groupId);

        e.reply("Removed the binding for group `" +
                groupId + "`.")
                .setEphemeral(true).queue();
    }

    private void showBindings(SlashCommandInteractionEvent e)
            throws Exception {

        StringBuilder message =
                new StringBuilder("**FK BINDS — Active bindings**\n");

        List<Database.GroupBinding> groups =
                db.groups(e.getGuild().getId());

        if (groups.isEmpty()) {
            message.append("No groups connected. Use `/bindgroup`.");
        }

        for (Database.GroupBinding group : groups) {
            message.append("\n**")
                    .append(group.name())
                    .append("** (`")
                    .append(group.id())
                    .append("`)\n");

            for (Database.RankBinding binding :
                    db.bindings(e.getGuild().getId(), group.id())) {

                message.append("• ")
                        .append(binding.rankName())
                        .append(" → <@&")
                        .append(binding.discordRoleId())
                        .append(">\n");
            }
        }

        e.reply(message.toString())
                .setEphemeral(true).queue();
    }

    private void startVerify(SlashCommandInteractionEvent e)
            throws Exception {

        e.deferReply(true).queue();

        RobloxApi.User user =
                roblox.findUser(
                        e.getOption("username").getAsString()
                );

        String code = "FKB-" +
                (100000 + random.nextInt(900000));

        db.savePending(
                e.getUser().getId(),
                user.id(),
                user.name(),
                code,
                Instant.now().getEpochSecond() + 900
        );

        e.getHook().sendMessage(
                "**FK BINDS — Verify your Roblox account**\n\n" +
                "Roblox username: **" + user.name() + "**\n\n" +
                "Add this code to your Roblox profile description:\n" +
                "`" + code + "`\n\n" +
                "Then run `/verifyconfirm` here.\n" +
                "This code expires in 15 minutes."
        ).queue();
    }

    private void confirmVerify(SlashCommandInteractionEvent e)
            throws Exception {

        Database.Pending pending =
                db.pending(e.getUser().getId());

        if (pending == null) {
            e.reply("No pending verification. Use `/verify` first.")
                    .setEphemeral(true).queue();
            return;
        }

        if (Instant.now().getEpochSecond() >
                pending.expiresAt()) {

            e.reply("Your code expired. Start `/verify` again.")
                    .setEphemeral(true).queue();
            return;
        }

        RobloxApi.User user = roblox.userById(
                pending.robloxId(),
                pending.username()
        );

        if (!user.description().contains(pending.code())) {
            e.reply(
                    "I couldn't find your code in your Roblox profile. " +
                    "Add it and try again."
            ).setEphemeral(true).queue();
            return;
        }

        db.finishVerify(
                e.getUser().getId(),
                pending.robloxId(),
                pending.username()
        );

        e.reply(
                "**Roblox account verified!**\n" +
                "Linked account: **" + pending.username() + "**\n" +
                "Now use `/update` to receive your group rank."
        ).setEphemeral(true).queue();
    }

    private void syncCommand(SlashCommandInteractionEvent e)
            throws Exception {

        Database.Verified verified =
                db.verified(e.getUser().getId());

        if (verified == null) {
            e.reply(
                    "You must verify first using `/verify`."
            ).setEphemeral(true).queue();
            return;
        }

        e.deferReply(true).queue();

        int changed = syncMember(
                e.getGuild(),
                e.getUser().getId(),
                verified.robloxId()
        );

        e.getHook().sendMessage(
                "**FK BINDS — Rank update complete!**\n" +
                "Role assignments updated: **" + changed + "**"
        ).queue();
    }

    private void whois(SlashCommandInteractionEvent e)
            throws Exception {

        User user = e.getOption("user").getAsUser();

        Database.Verified verified =
                db.verified(user.getId());

        if (verified == null) {
            e.reply("That member has not linked a Roblox account.")
                    .setEphemeral(true).queue();
            return;
        }

        e.reply(
                "**" + user.getName() + "** is linked to Roblox user **" +
                verified.username() + "** (`" +
                verified.robloxId() + "`)."
        ).setEphemeral(true).queue();
    }

    private int syncMember(
            Guild guild,
            String discordId,
            String robloxId
    ) throws Exception {

        List<RobloxApi.Membership> memberships =
                roblox.memberships(robloxId);

        int changed = 0;

        for (Database.GroupBinding group :
                db.groups(guild.getId())) {

            Database.RankBinding target = null;

            for (RobloxApi.Membership membership : memberships) {

                if (Long.toString(membership.groupId())
                        .equals(group.id())) {

                    for (Database.RankBinding binding :
                            db.bindings(guild.getId(), group.id())) {

                        if (binding.rankId() ==
                                membership.roleId()) {
                            target = binding;
                            break;
                        }
                    }
                }
            }

            List<Database.RankBinding> bound =
                    db.bindings(guild.getId(), group.id());

            final Database.RankBinding finalTarget = target;

            guild.retrieveMemberById(discordId).queue(member -> {

                for (Database.RankBinding binding : bound) {
                    Role role = guild.getRoleById(
                            binding.discordRoleId()
                    );

                    if (role == null ||
                            role.getIdLong() ==
                            guild.getPublicRole().getIdLong()) {
                        continue;
                    }

                    if (finalTarget == null ||
                            !binding.discordRoleId().equals(
                                    finalTarget.discordRoleId()
                            )) {

                        if (member.getRoles().contains(role)) {
                            guild.removeRoleFromMember(
                                    member, role
                            ).queue();
                        }
                    }
                }

                if (finalTarget != null) {
                    Role role = guild.getRoleById(
                            finalTarget.discordRoleId()
                    );

                    if (role != null &&
                            !member.getRoles().contains(role)) {
                        guild.addRoleToMember(
                                member, role
                        ).queue();
                    }
                }

            }, error -> System.err.println(
                    "Could not retrieve member: " +
                    error.getMessage()
            ));

            if (target != null) {
                changed++;
            }
        }

        return changed;
    }

    private String safe(String message) {
        if (message == null) {
            return "Unexpected error";
        }

        return message.replace("@", "＠");
    }
}
