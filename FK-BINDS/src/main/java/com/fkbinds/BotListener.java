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
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

public class BotListener extends ListenerAdapter {
    private final Database db;
    private final RobloxApi roblox;
    private final ScheduledExecutorService scheduler=Executors.newSingleThreadScheduledExecutor();
    private final SecureRandom random=new SecureRandom();

    public BotListener(Database db,RobloxApi roblox){this.db=db;this.roblox=roblox;}

    public void registerCommands(JDA jda) {
        List<CommandData> commands=new ArrayList<>();
        commands.add(Commands.slash("bindgroup","Automatically bind Roblox ranks to same-named Discord roles")
                .addOption(OptionType.STRING,"groupid","Roblox group ID",true)
                .setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER)));
        commands.add(Commands.slash("unbindgroup","Remove a Roblox group's bindings")
                .addOption(OptionType.STRING,"groupid","Roblox group ID",true)
                .setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER)));
        commands.add(Commands.slash("bindings","Show this server's FK BINDS configuration"));
        commands.add(Commands.slash("verify","Start Roblox account verification")
                .addOption(OptionType.STRING,"username","Your Roblox username",true));
        commands.add(Commands.slash("verifyconfirm","Confirm the code in your Roblox profile description"));
        commands.add(Commands.slash("sync","Sync your Discord roles from your linked Roblox account"));
        commands.add(Commands.slash("whois","Show a member's linked Roblox account")
                .addOption(OptionType.USER,"user","Discord member",true));
        jda.updateCommands().addCommands(commands).queue();
    }

    public void startAutomaticSync(JDA jda) {
        scheduler.scheduleAtFixedRate(()->{
            for(Guild guild:jda.getGuilds()) {
                try {
                    for(Database.VerifiedMember v:db.allVerified()) {
                        if(guild.getMemberById(v.discordId())!=null) syncMember(guild,v.discordId(),v.robloxId());
                    }
                } catch(Exception e){System.err.println("FK BINDS auto-sync issue in "+guild.getId()+": "+e.getMessage());}
            }
        },1,5,TimeUnit.MINUTES);
    }

    @Override public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if(event.getGuild()==null){event.reply("FK BINDS commands must be used in a server.").setEphemeral(true).queue();return;}
        try {
            switch(event.getName()) {
                case "bindgroup" -> bindGroup(event);
                case "unbindgroup" -> unbindGroup(event);
                case "bindings" -> showBindings(event);
                case "verify" -> startVerify(event);
                case "verifyconfirm" -> confirmVerify(event);
                case "sync" -> syncCommand(event);
                case "whois" -> whois(event);
                default -> event.reply("Unknown FK BINDS command.").setEphemeral(true).queue();
            }
        } catch(Exception e) {
            event.reply("FK BINDS error: "+safe(e.getMessage())).setEphemeral(true).queue();
        }
    }

    private void bindGroup(SlashCommandInteractionEvent e) throws Exception {
        String gid=e.getOption("groupid").getAsString().trim();
        if(!gid.matches("\\d{1,20}")){e.reply("Enter a valid numeric Roblox group ID.").setEphemeral(true).queue();return;}
        e.deferReply(true).queue();
        String groupName=roblox.groupName(gid);
        List<RobloxApi.GroupRole> ranks=roblox.groupRoles(gid);
        Map<String,Role> discordRoles=new HashMap<>();
        for(Role role:e.getGuild().getRoles()) discordRoles.put(role.getName().trim().toLowerCase(Locale.ROOT),role);
        Map<Long,String> matched=new HashMap<>();
        int count=0;
        for(RobloxApi.GroupRole rank:ranks) {
            Role role=discordRoles.get(rank.name().trim().toLowerCase(Locale.ROOT));
            if(role!=null){matched.put(rank.id(),role.getId());count++;}
        }
        db.saveGroup(e.getGuild().getId(),gid,groupName,ranks,matched);
        e.getHook().sendMessage("**FK BINDS — Group bound!**\nRoblox group: **"+groupName+"** (`"+gid+"`)\nMatched **"+count+"** of **"+ranks.size()+"** ranks to Discord roles.\nUnmatched ranks were skipped. Use `/bindings` to review.").queue();
    }
    private void unbindGroup(SlashCommandInteractionEvent e) throws Exception {
        String gid=e.getOption("groupid").getAsString().trim();
        db.unbind(e.getGuild().getId(),gid);
        e.reply("FK BINDS: Removed bindings for group `"+gid+"`.").setEphemeral(true).queue();
    }
    private void showBindings(SlashCommandInteractionEvent e) throws Exception {
        StringBuilder b=new StringBuilder("**FK BINDS — Active bindings**\n");
        List<Database.GroupBinding> groups=db.groups(e.getGuild().getId());
        if(groups.isEmpty()) b.append("No groups bound yet. Run `/bindgroup groupid:<ID>`.");
        for(Database.GroupBinding g:groups) {
            b.append("\n**").append(g.name()).append("** (`").append(g.id()).append("`)\n");
            for(Database.RankBinding r:db.bindings(e.getGuild().getId(),g.id()))
                b.append("• ").append(r.rankName()).append(" → <@&").append(r.discordRoleId()).append(">\n");
        }
        e.reply(b.toString()).setEphemeral(true).queue();
    }
    private void startVerify(SlashCommandInteractionEvent e) throws Exception {
        e.deferReply(true).queue();
        RobloxApi.User u=roblox.findUser(e.getOption("username").getAsString());
        String code="FKB-"+(100000+random.nextInt(900000));
        db.savePending(e.getUser().getId(),u.id(),u.name(),code,Instant.now().getEpochSecond()+900);
        e.getHook().sendMessage("To verify **"+u.name()+"**, temporarily add this exact code to your Roblox profile description:\n`"+code+"`\nThen run `/verifyconfirm` here. The code expires in 15 minutes.").queue();
    }
    private void confirmVerify(SlashCommandInteractionEvent e) throws Exception {
        Database.Pending p=db.pending(e.getUser().getId());
        if(p==null){e.reply("No pending verification. Start with `/verify username:<Roblox username>`.").setEphemeral(true).queue();return;}
        if(Instant.now().getEpochSecond()>p.expiresAt()){e.reply("That code expired. Start `/verify` again.").setEphemeral(true).queue();return;}
        RobloxApi.User u=roblox.userById(p.robloxId(),p.username());
        if(!u.description().contains(p.code())){e.reply("I couldn't find your code in that Roblox profile description yet. Add it and try again.").setEphemeral(true).queue();return;}
        db.finishVerify(e.getUser().getId(),p.robloxId(),p.username());
        e.reply("**Roblox account verified!** Linked **"+p.username()+"**. Run `/sync` to receive your group roles.").setEphemeral(true).queue();
    }
    private void syncCommand(SlashCommandInteractionEvent e) throws Exception {
        Database.Verified v=db.verified(e.getUser().getId());
        if(v==null){e.reply("Verify first with `/verify username:<Roblox username>`.").setEphemeral(true).queue();return;}
        e.deferReply(true).queue();
        int changed=syncMember(e.getGuild(),e.getUser().getId(),v.robloxId());
        e.getHook().sendMessage("FK BINDS sync complete. Updated **"+changed+"** role assignment(s).").queue();
    }
    private void whois(SlashCommandInteractionEvent e) throws Exception {
        User user=e.getOption("user").getAsUser();
        Database.Verified v=db.verified(user.getId());
        e.reply(v==null?"That Discord user has not linked a Roblox account.":"**"+user.getName()+"** is linked to Roblox user **"+v.username()+"** (`"+v.robloxId()+"`).").setEphemeral(true).queue();
    }

    private int syncMember(Guild guild,String discordId,String robloxId) throws Exception {
        List<RobloxApi.Membership> memberships=roblox.memberships(robloxId);
        int changed=0;
        for(Database.GroupBinding group:db.groups(guild.getId())) {
            Database.RankBinding target=null;
            for(RobloxApi.Membership m:memberships) if(Long.toString(m.groupId()).equals(group.id())) {
                for(Database.RankBinding b:db.bindings(guild.getId(),group.id())) if(b.rankId()==m.roleId()) target=b;
            }
            List<Database.RankBinding> bound=db.bindings(guild.getId(),group.id());
            final Database.RankBinding finalTarget=target;
            guild.retrieveMemberById(discordId).queue(member->{
                for(Database.RankBinding b:bound) {
                    Role role=guild.getRoleById(b.discordRoleId());
                    if(role==null || role.getIdLong()==guild.getPublicRole().getIdLong()) continue;
                    if(finalTarget==null || !b.discordRoleId().equals(finalTarget.discordRoleId())) {
                        if(member.getRoles().contains(role)) guild.removeRoleFromMember(member,role).queue();
                    }
                }
                if(finalTarget!=null) {
                    Role role=guild.getRoleById(finalTarget.discordRoleId());
                    if(role!=null && !member.getRoles().contains(role)) guild.addRoleToMember(member,role).queue();
                }
            });
            if(target!=null) changed++;
        }
        return changed;
    }
    private String safe(String s){return s==null?"Unexpected error":s.replace("@","＠");}
}
