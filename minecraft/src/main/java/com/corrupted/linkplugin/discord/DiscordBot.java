package com.corrupted.linkplugin.discord;

import com.corrupted.linkplugin.LinkPlugin;
import com.corrupted.linkplugin.config.ConfigManager;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.*;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.PrivateChannel;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.dv8tion.jda.api.interactions.components.text.TextInput;
import net.dv8tion.jda.api.interactions.components.text.TextInputStyle;
import net.dv8tion.jda.api.interactions.modals.Modal;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.MemberCachePolicy;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DiscordBot extends ListenerAdapter {

    private final LinkPlugin plugin;
    private JDA jda;
    private final Map<String, Boolean> pendingLinks = new ConcurrentHashMap<>();

    public DiscordBot(LinkPlugin plugin) {
        this.plugin = plugin;
    }

    public void start(String token) throws Exception {
        jda = JDABuilder.createDefault(token)
                .setMemberCachePolicy(MemberCachePolicy.ALL)
                .enableIntents(GatewayIntent.GUILD_MEMBERS, GatewayIntent.MESSAGE_CONTENT)
                .addEventListeners(this)
                .build();
        jda.awaitReady();
        registerCommands();
    }

    public void shutdown() {
        if (jda != null) jda.shutdown();
    }

    public boolean isConnected() {
        return jda != null && jda.getStatus() == JDA.Status.CONNECTED;
    }

    private Guild getGuild() {
        String gid = plugin.getConfigManager().getConfigString("discord.guild_id");
        if (gid == null || gid.isEmpty()) return null;
        return jda.getGuildById(gid);
    }

    private ConfigManager cfg() {
        return plugin.getConfigManager();
    }

    // ─── Command Registration ───

    private void registerCommands() {
        Guild guild = getGuild();
        if (guild == null) return;

        guild.updateCommands().addCommands(
                Commands.slash("link", "Start Discord-Minecraft account linking"),
                Commands.slash("apply", "Apply for roles")
                        .addSubcommands(new SubcommandData("filler", "Learn how to get the Filler role"))
                        .addSubcommands(new SubcommandData("voice", "Begin age verification (13+)")
                                .addOption(OptionType.USER, "user", "Apply for another user (staff only)", false))
                        .addSubcommands(new SubcommandData("actor", "Apply for the Actor role"))
                        .addSubcommands(new SubcommandData("inactive_lore", "Apply for Inactive Lore"))
                        .addSubcommands(new SubcommandData("active_lore", "Apply for Active Lore")),
                Commands.slash("accept", "Accept an application")
                        .addOptions(new OptionData(OptionType.STRING, "role", "Application type", true)
                                .addChoice("Voice", "voice")
                                .addChoice("Actor", "actor")
                                .addChoice("Inactive Lore", "inactive_lore")
                                .addChoice("Active Lore", "active_lore"))
                        .addOption(OptionType.USER, "user", "Applicant", true),
                Commands.slash("deny", "Deny an application")
                        .addOptions(new OptionData(OptionType.STRING, "role", "Application type", true)
                                .addChoice("Voice", "voice")
                                .addChoice("Actor", "actor")
                                .addChoice("Inactive Lore", "inactive_lore")
                                .addChoice("Active Lore", "active_lore"))
                        .addOption(OptionType.USER, "user", "Applicant", true)
                        .addOption(OptionType.STRING, "reason", "Reason for denial", false),
                Commands.slash("assign", "Manually assign a role")
                        .addOption(OptionType.USER, "user", "User to assign", true)
                        .addOptions(new OptionData(OptionType.STRING, "role", "Role to assign", true)
                                .addChoice("Filler", "filler")
                                .addChoice("Voice", "voice")
                                .addChoice("Voice Applicant", "voice_applicant")
                                .addChoice("Actor", "actor")
                                .addChoice("Actor Applicant", "actor_applicant")
                                .addChoice("Inactive Lore", "inactive_lore")
                                .addChoice("Inactive Lore Applicant", "inactive_lore_applicant")
                                .addChoice("Active Lore", "active_lore")
                                .addChoice("Inactive Lore Reviewer", "inactive_lore_reviewer")
                                .addChoice("Protagonist", "protagonist")
                                .addChoice("Lore+", "lore_plus")
                                .addChoice("Lore+ Admin", "lore_plus_admin")
                                .addChoice("Admin", "admin")),
                Commands.slash("delete_application", "Delete an application channel")
                        .addOptions(new OptionData(OptionType.STRING, "role", "Application type", true)
                                .addChoice("Inactive Lore", "inactive_lore")
                                .addChoice("Active Lore", "active_lore"))
                        .addOption(OptionType.USER, "user", "Applicant", true),
                Commands.slash("ping", "Check bot status"),
                Commands.slash("reload", "Reload configuration files"),
                Commands.slash("lookup", "Look up all data for a user (admin only)")
                        .addOption(OptionType.USER, "user", "User to look up", true)
        ).queue();
    }

    // ─── Event: Ready ───

    @Override
    public void onReady(ReadyEvent event) {
        plugin.getLogger().info("Discord bot logged in as " + event.getJDA().getSelfUser().getAsTag());
    }

    // ─── Slash Commands ───

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if (event.getGuild() == null) return;
        try {
            switch (event.getName()) {
                case "link" -> handleLink(event);
                case "apply" -> {
                    String sub = event.getSubcommandName();
                    if (sub != null) {
                        switch (sub) {
                            case "filler" -> handleApplyFiller(event);
                            case "voice" -> handleApplyVoice(event);
                            case "actor" -> handleApplyActor(event);
                            case "inactive_lore" -> handleApplyInactiveLore(event);
                            case "active_lore" -> handleApplyActiveLore(event);
                        }
                    }
                }
                case "accept" -> handleAccept(event);
                case "deny" -> handleDeny(event);
                case "assign" -> handleAssign(event);
                case "delete_application" -> handleDeleteApplication(event);
                case "ping" -> handlePing(event);
                case "reload" -> handleReload(event);
                case "lookup" -> handleLookup(event);
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Discord command error: " + e.getMessage());
            reply(event, "\u274c An error occurred.", true);
        }
    }

    // ─── Buttons ───

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        String id = event.getComponentId();
        try {
            if (id.startsWith("questionnaire:")) {
                String code = id.substring("questionnaire:".length());
                showQuestionnaire(event, code);
            } else if (id.startsWith("age_yes:")) {
                handleAgeYes(event, id.substring("age_yes:".length()));
            } else if (id.startsWith("age_no:")) {
                handleAgeNo(event, id.substring("age_no:".length()));
            } else if (id.startsWith("svc_yes:")) {
                handleSvcYes(event, id.substring("svc_yes:".length()));
            } else if (id.startsWith("svc_no:")) {
                handleSvcNo(event, id.substring("svc_no:".length()));
            } else if (id.startsWith("lore_approve:")) {
                handleLoreApprove(event, id.substring("lore_approve:".length()));
            } else if (id.startsWith("lore_reject:")) {
                handleLoreReject(event, id.substring("lore_reject:".length()));
            } else if (id.startsWith("panel_approve:")) {
                handlePanelApprove(event, id.substring("panel_approve:".length()));
            } else if (id.startsWith("panel_deny:")) {
                handlePanelDeny(event, id.substring("panel_deny:".length()));
            } else if (id.startsWith("panel_approve_reason:")) {
                handlePanelApproveWithReason(event, id.substring("panel_approve_reason:".length()));
            } else if (id.startsWith("panel_deny_reason:")) {
                handlePanelDenyWithReason(event, id.substring("panel_deny_reason:".length()));
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Button error: " + e.getMessage());
            reply(event, "\u274c An error occurred.", true);
        }
    }

    // ─── Modals ───

    @Override
    public void onModalInteraction(ModalInteractionEvent event) {
        String id = event.getModalId();
        try {
            if (id.startsWith("questionnaire:")) {
                handleQuestionnaireSubmit(event, id.substring("questionnaire:".length()));
            } else if (id.startsWith("panel_reason:")) {
                handlePanelReasonSubmit(event, id.substring("panel_reason:".length()));
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Modal error: " + e.getMessage());
            reply(event, "\u274c An error occurred.", true);
        }
    }

    // ════════════════════════════════════════════════════════════════
    //  LINKING
    // ════════════════════════════════════════════════════════════════

    private void handleLink(SlashCommandInteractionEvent event) {
        String uid = event.getUser().getId();
        try {
            if (plugin.getDatabaseManager().isLinked(uid)) {
                Map<String, String> acct = plugin.getDatabaseManager().getLinkedAccount(uid);
                reply(event, cfg().getMessage("linking.already_linked",
                    "Already linked to **{minecraft_ign}**.",
                    Map.of("minecraft_ign", acct != null ? acct.get("minecraft_ign") : "?")), true);
                return;
            }
            logEntry("Link Initiated", event.getUser().getName(), uid, "Filler", event.getUser().getName());
            int ttl = cfg().getConfigInt("linking.code_ttl_hours", 24);
            String code = plugin.getDatabaseManager().generateLinkingCode(uid, ttl);
            String ip = cfg().getConfigString("minecraft.server_ip", "play.example.com");
            String body = cfg().getMessage("linking.dm_instructions",
                "Code: {code}\nJoin {server_ip} and run /link {code}",
                Map.of("code", code, "server_ip", ip, "ttl_hours", String.valueOf(ttl)));

            event.getUser().openPrivateChannel().queue(pc -> {
                pc.sendMessage(body).queue(
                    s -> reply(event, "Check your DMs for linking instructions!", true),
                    f -> reply(event, cfg().getMessage("general.cannot_dm",
                        "I couldn't DM you. Enable DMs from server members."), true)
                );
            });
        } catch (SQLException e) {
            plugin.getLogger().severe("Link error: " + e.getMessage());
            reply(event, "\u274c Database error. Try again later.", true);
        }
    }

    private void showQuestionnaire(ButtonInteractionEvent event, String code) {
        List<Map<?, ?>> customQs = cfg().getConfigMapList("applications.custom_questions");
        String tzMode = cfg().getConfigString("applications.timezone_mode", "free_text");
        List<String> tzOpts = cfg().getConfigStringList("applications.timezone_options");
        String ctMode = cfg().getConfigString("applications.community_time_mode", "free_text");
        List<String> ctOpts = cfg().getConfigStringList("applications.community_time_options");

        Modal.Builder modal = Modal.create("questionnaire:" + code,
            cfg().getMessage("linking.questionnaire_title", "Account Linking Questionnaire"));

        String tzLabel = "Timezone";
        if ("dropdown".equals(tzMode) && !tzOpts.isEmpty())
            tzLabel += " (" + String.join(", ", tzOpts) + ")";
        modal.addActionRow(TextInput.create("timezone", tzLabel, TextInputStyle.SHORT)
            .setPlaceholder("e.g. EST, PST, GMT").setRequired(true).setMaxLength(100).build());

        String ctLabel = "Time in Community";
        if ("dropdown".equals(ctMode) && !ctOpts.isEmpty())
            ctLabel += " (" + String.join(", ", ctOpts) + ")";
        modal.addActionRow(TextInput.create("community_time", ctLabel, TextInputStyle.SHORT)
            .setPlaceholder("e.g. 3 months").setRequired(true).setMaxLength(200).build());

        for (Map<?, ?> q : customQs) {
            String qid = (String) q.get("id");
            String label = (String) q.get("label");
            if (label != null && label.length() > 45) label = label.substring(0, 45);
            boolean required = q.get("required") instanceof Boolean ? (Boolean) q.get("required") : true;
            boolean isParagraph = "paragraph".equals(q.get("type"));
            TextInputStyle style = isParagraph ? TextInputStyle.PARAGRAPH : TextInputStyle.SHORT;
            TextInput.Builder tb = TextInput.create(qid, label != null ? label : qid, style)
                .setRequired(required);
            if (isParagraph) tb.setMaxLength(1000);
            else tb.setMaxLength(256);
            modal.addActionRow(tb.build());
        }
        event.replyModal(modal.build()).queue();
    }

    private void handleQuestionnaireSubmit(ModalInteractionEvent event, String code) {
        String uid = event.getUser().getId();
        try {
            for (var comp : event.getValues()) {
                plugin.getDatabaseManager().storeQuestionnaireResponse(uid, code, comp.getId(), comp.getAsString());
            }
            reply(event, "\u2705 Questionnaire submitted! Thank you.", true);
        } catch (SQLException e) {
            plugin.getLogger().severe("Questionnaire error: " + e.getMessage());
            reply(event, "\u274c Error saving responses.", true);
        }
    }

    public void completeLinking(String discordId, String minecraftIgn) {
        Guild guild = getGuild();
        if (guild == null) return;
        try {
            guild.retrieveMemberById(discordId).queue(member -> {
                assignRole(member, "filler", null, "Account linking completed", "System");
                try {
                    plugin.getDatabaseManager().cancelAllPendingApplications(discordId);
                    plugin.getDatabaseManager().logAction(discordId, "link", member.getEffectiveName(),
                        "Filler", "System", "Linked Minecraft account: " + minecraftIgn);
                } catch (SQLException e) {
                    plugin.getLogger().severe("DB error after linking: " + e.getMessage());
                }
                String linkMsg = cfg().getMessage("linking.link_complete",
                    "\u2705 Account linked! {mention} is now synced with **{minecraft_ign}**.",
                    Map.of("mention", member.getAsMention(), "minecraft_ign", minecraftIgn));
                sendNotification(linkMsg);
                member.getUser().openPrivateChannel().queue(
                    pc -> pc.sendMessage(cfg().getMessage("linking.success_message",
                        "Linked to **{minecraft_ign}**! You now have **{role_name}**.\n\nGo back to Discord for more instructions.",
                        Map.of("minecraft_ign", minecraftIgn, "role_name",
                            "Filler"))).queue(s -> {}, f -> {}),
                    f -> plugin.getLogger().warning("Cannot DM user " + discordId + ": " + f.getMessage())
                );
            }, fail -> plugin.getLogger().warning("Member not found in guild: " + discordId));
        } catch (Exception e) {
            plugin.getLogger().severe("completeLinking error: " + e.getMessage());
        }
    }

    // ════════════════════════════════════════════════════════════════
    //  FILLER
    // ════════════════════════════════════════════════════════════════

    private void handleApplyFiller(SlashCommandInteractionEvent event) {
        Member member = event.getMember();
        if (member != null && hasRole(member, cfg().getRoleId("filler"))) {
            reply(event, cfg().getMessage("age_verification.already_has_role",
                "You already have **{role_name}**.", Map.of("role_name", "Filler")), true);
            return;
        }
        reply(event, "To get the **Filler** role, use **`/link`** to link your Discord account with your Minecraft account.", true);
    }

    // ════════════════════════════════════════════════════════════════
    //  VOICE APPLICATION
    // ════════════════════════════════════════════════════════════════

    private void handleApplyVoice(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) return;

        if (!hasRole(member, cfg().getRoleId("filler"))) {
            reply(event, cfg().getMessage("age_verification.missing_prerequisite",
                "You need **{required_role}** first.",
                Map.of("required_role", "Filler", "role_name", "Voice")), true);
            return;
        }
        if (hasRole(member, cfg().getRoleId("voice"))) {
            reply(event, cfg().getMessage("age_verification.already_has_role",
                "You already have **{role_name}**.", Map.of("role_name", "Voice")), true);
            return;
        }
        try {
            String pending = plugin.getDatabaseManager().getPendingApplicantRole(member.getId());
            if (pending != null) {
                reply(event, cfg().getMessage("general.applicant_role_exists",
                    "You already have a pending application."), true);
                return;
            }
            Duration cd = plugin.getDatabaseManager().getCooldown(member.getId(), "voice");
            if (cd != null) {
                reply(event, "Your previous Voice application was denied. Reapply in "
                    + formatDuration(cd) + ".", true);
                return;
            }
            plugin.getDatabaseManager().createApplication(member.getId(), "voice");
        } catch (SQLException e) {
            reply(event, "\u274c Database error.", true);
            return;
        }

        logEntry("Voice Apply", member.getEffectiveName(), member.getId(), "Voice", member.getEffectiveName());
        sendApplicationPanel(guild, member, "voice", null);
        String prompt = cfg().getMessage("age_verification.prompt",
            "By continuing, you confirm you are **13 years of age or older**. Do you agree?");
        String uid = member.getId();
        member.getUser().openPrivateChannel().queue(pc -> {
            pc.sendMessage(prompt)
                .addActionRow(
                    Button.success("age_yes:" + uid, cfg().getMessage("age_verification.yes_button", "Yes, I am 13+")),
                    Button.danger("age_no:" + uid, cfg().getMessage("age_verification.no_button", "No"))
                ).queue(
                    s -> reply(event, "Check your DMs for the age verification prompt!", true),
                    f -> reply(event, cfg().getMessage("general.cannot_dm",
                        "I couldn't DM you."), true)
                );
        });
    }

    private void handleAgeYes(ButtonInteractionEvent event, String uid) {
        if (!event.getUser().getId().equals(uid)) {
            reply(event, "This is not your verification.", true);
            return;
        }
        String svcPrompt = cfg().getMessage("age_verification.svc_prompt",
            "Do you have the **Simple Voice Chat** mod installed?\n\nDownload: {modrinth_url}",
            Map.of("modrinth_url", cfg().getConfigString("voice.modrinth_url", "https://modrinth.com/plugin/simple-voice-chat")));
        event.getUser().openPrivateChannel().queue(pc -> {
            pc.sendMessage(svcPrompt)
                .addActionRow(
                    Button.success("svc_yes:" + uid, cfg().getMessage("age_verification.svc_yes_button", "Yes, I have SVC installed")),
                    Button.danger("svc_no:" + uid, cfg().getMessage("age_verification.svc_no_button", "Not yet, I need to install it"))
                ).queue();
        });
        logEntry("Age Verified", event.getUser().getName(), uid, "Voice", event.getUser().getName());
        reply(event, cfg().getMessage("age_verification.success",
            "\u2705 Age verified. Check your DMs for the next step.", Map.of()), true);
    }

    private void handleAgeNo(ButtonInteractionEvent event, String uid) {
        if (!event.getUser().getId().equals(uid)) {
            reply(event, "This is not your verification.", true);
            return;
        }
        logEntry("Age Declined", event.getUser().getName(), uid, "Voice", event.getUser().getName());
        reply(event, cfg().getMessage("age_verification.no_response",
            "Thank you for your honesty. You can retry at any time."), true);
    }

    private void handleSvcYes(ButtonInteractionEvent event, String uid) {
        if (!event.getUser().getId().equals(uid)) {
            reply(event, "This is not your verification.", true);
            return;
        }
        Guild guild = getGuild();
        if (guild == null) return;
        guild.retrieveMemberById(uid).queue(member -> {
            assignRole(member, "voice_applicant", null, "SVC mod confirmed", event.getUser().getName());
            logEntry("SVC Confirmed", member.getEffectiveName(), uid, "Voice Applicant", "System");
            reply(event, cfg().getMessage("age_verification.svc_yes_response",
                "\u2705 Great! You have been assigned the **Voice Applicant** role.", Map.of()), true);
        }, fail -> plugin.getLogger().warning("SVC yes: member not found " + uid));
    }

    private void handleSvcNo(ButtonInteractionEvent event, String uid) {
        if (!event.getUser().getId().equals(uid)) {
            reply(event, "This is not your verification.", true);
            return;
        }
        String msg = cfg().getMessage("age_verification.svc_no_response",
            "You need to install Simple Voice Chat to proceed.\nDownload: {modrinth_url}",
            Map.of("modrinth_url", cfg().getConfigString("voice.modrinth_url", "https://modrinth.com/plugin/simple-voice-chat")));
        logEntry("SVC Declined", event.getUser().getName(), uid, "Voice", "System");
        reply(event, msg, true);
        try {
            plugin.getDatabaseManager().updateApplicationStatus(uid, "voice", "denied", "System", "SVC mod not installed");
        } catch (SQLException e) {
            plugin.getLogger().warning("SVC deny DB error: " + e.getMessage());
        }
    }

    // ════════════════════════════════════════════════════════════════
    //  ACTOR APPLICATION
    // ════════════════════════════════════════════════════════════════

    private void handleApplyActor(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) return;

        if (!hasRole(member, cfg().getRoleId("voice"))) {
            reply(event, cfg().getMessage("actor.missing_voice",
                "You need the **Voice** role first."), true);
            return;
        }
        if (hasRole(member, cfg().getRoleId("actor"))) {
            reply(event, cfg().getMessage("age_verification.already_has_role",
                "You already have **{role_name}**.", Map.of("role_name", "Actor")), true);
            return;
        }
        try {
            Duration cd = plugin.getDatabaseManager().getCooldown(member.getId(), "actor");
            if (cd != null) {
                reply(event, cfg().getMessage("actor.cooldown",
                    "Reapply in **{remaining_cooldown}**.",
                    Map.of("remaining_cooldown", formatDuration(cd))), true);
                return;
            }
            OffsetDateTime joined = member.getTimeJoined();
            long days = ChronoUnit.DAYS.between(joined, OffsetDateTime.now());
            if (days < 7) {
                long remaining = 7 - days;
                reply(event, cfg().getMessage("actor.membership_requirement",
                    "Need **{required_days} days**. You've been here **{current_days} days**. Try again in **{remaining_days} day(s)**.",
                    Map.of("required_days", "7", "current_days", String.valueOf(days),
                           "remaining_days", String.valueOf(remaining))), true);
                return;
            }
            plugin.getDatabaseManager().createApplication(member.getId(), "actor");
            plugin.getDatabaseManager().updateApplicationStatus(member.getId(), "actor", "approved", "System", null);
        } catch (SQLException e) {
            reply(event, "\u274c Database error.", true);
            return;
        }
        assignRole(member, "actor", null, "Auto-assigned (Voice + 7d member)", "System");
        sendApplicationPanel(guild, member, "actor", null);
        reply(event, cfg().getMessage("actor.success",
            "\u2705 You have been assigned the **Actor** role!"), true);
    }

    // ════════════════════════════════════════════════════════════════
    //  LORE APPLICATIONS (shared channel creation)
    // ════════════════════════════════════════════════════════════════

    private void handleApplyInactiveLore(SlashCommandInteractionEvent event) throws Exception {
        handleLoreApply(event, "inactive_lore", cfg().getRoleId("actor"),
            cfg().getMessage("inactive_lore.missing_actor", "Need Actor role."));
    }

    private void handleApplyActiveLore(SlashCommandInteractionEvent event) throws Exception {
        handleLoreApply(event, "active_lore", cfg().getRoleId("inactive_lore"),
            cfg().getMessage("active_lore.missing_inactive", "Need Inactive Lore role."));
    }

    private void handleLoreApply(SlashCommandInteractionEvent event, String roleType,
                                  String prereqRoleId, String missingMsg) throws Exception {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) return;

        if (!hasRole(member, prereqRoleId)) {
            reply(event, missingMsg, true);
            return;
        }
        try {
            Duration cd = plugin.getDatabaseManager().getCooldown(member.getId(), roleType);
            if (cd != null) {
                String key = roleType + ".cooldown";
                reply(event, cfg().getMessage(key, "Reapply in **{remaining_cooldown}**.",
                    Map.of("remaining_cooldown", formatDuration(cd))), true);
                return;
            }
            String pending = plugin.getDatabaseManager().getPendingApplicantRole(member.getId());
            if (pending != null) {
                reply(event, cfg().getMessage("general.applicant_role_exists",
                    "You already have a pending applicant role."), true);
                return;
            }
            if (!plugin.getDatabaseManager().createApplication(member.getId(), roleType)) {
                reply(event, cfg().getMessage(roleType + ".already_applied",
                    "You already have an active application."), true);
                return;
            }
        } catch (SQLException e) {
            reply(event, "\u274c Database error.", true);
            return;
        }

        String reviewerKey = roleType.equals("active_lore") ? "protagonist" : "inactive_lore_reviewer";
        String reviewerRoleId = cfg().getRoleId(reviewerKey);
        Role reviewerRole = reviewerRoleId != null ? guild.getRoleById(reviewerRoleId) : null;
        String revMention = reviewerRole != null ? reviewerRole.getAsMention()
            : reviewerKey.replace('_', ' ');

        String username = member.getEffectiveName().replaceAll("[^a-zA-Z0-9-]", "").toLowerCase();
        if (username.length() > 20) username = username.substring(0, 20);
        String chanName = cfg().getMessage(roleType + ".channel_name",
            roleType.equals("active_lore") ? "active-lore-application-" + username
                                           : "lore-application-" + username,
            Map.of("username", username));

        String catName = cfg().getConfigString("applications.category_name", "Applications");
        List<Category> cats = guild.getCategoriesByName(catName, true);
        Category category = cats.isEmpty() ? guild.createCategory(catName).complete() : cats.get(0);

        List<PermissionOverride> existing = category.getPermissionOverrides();
        guild.createTextChannel(chanName, category)
            .addRolePermissionOverride(guild.getPublicRole().getIdLong(), 0, Permission.VIEW_CHANNEL.getRawValue())
            .addRolePermissionOverride(guild.getRoleById(prereqRoleId).getIdLong(),
                Permission.VIEW_CHANNEL.getRawValue() | Permission.MESSAGE_SEND.getRawValue()
                    | Permission.MESSAGE_HISTORY.getRawValue(), 0)
            .queue(channel -> {
                try {
                    plugin.getDatabaseManager().saveApplicationChannel(member.getId(), roleType,
                        String.valueOf(channel.getIdLong()));
                } catch (SQLException e) {
                    plugin.getLogger().severe("DB save channel error: " + e.getMessage());
                }

                if (reviewerRole != null) {
                    channel.upsertPermissionOverride(reviewerRole)
                        .grant(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND,
                               Permission.MESSAGE_HISTORY)
                        .queue();
                }
                String lorePlusId = cfg().getRoleId("lore_plus");
                if (lorePlusId != null) {
                    Role lp = guild.getRoleById(lorePlusId);
                    if (lp != null) {
                        channel.upsertPermissionOverride(lp)
                            .grant(Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY)
                            .deny(Permission.MESSAGE_SEND)
                            .queue();
                    }
                }

                List<String> questions = cfg().getMessageList(roleType + ".starter_questions");
                String qText;
                if (questions.isEmpty()) {
                    qText = "No starter questions configured.";
                } else {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < questions.size(); i++)
                        sb.append(i + 1).append(". ").append(questions.get(i)).append("\n");
                    qText = sb.toString();
                }

                String desc = cfg().getMessage(roleType + ".channel_description",
                    "This is your application. The **{reviewer_role}** team will review.",
                    Map.of("reviewer_role", revMention));

                String embedText = "**" + roleType.replace('_', ' ').toUpperCase() + " APPLICATION**\n"
                    + desc + "\n\n**Starter Questions:**\n" + qText;

                channel.sendMessage((member.getAsMention() + " " + revMention).trim())
                    .queue(m -> {
                        String approveId = "lore_approve:" + member.getId() + ":" + roleType;
                        String rejectId = "lore_reject:" + member.getId() + ":" + roleType;
                        String title = roleType.replace('_', ' ').toUpperCase();
                        channel.sendMessage("**" + title + " APPLICATION**\n" + desc
                            + "\n\n**Starter Questions:**\n" + qText)
                            .addActionRow(
                                Button.success(approveId, "Approve"),
                                Button.danger(rejectId, "Reject")
                            ).queue(pin -> pin.pin().queue());
                    });

                String applicantKey = roleType.equals("inactive_lore") ? roleType + "_applicant" : null;
                if (applicantKey != null) {
                    Role appRole = guild.getRoleById(cfg().getRoleId(applicantKey));
                    if (appRole != null) guild.addRoleToMember(member, appRole)
                        .reason(roleType + " application started").queue();
                }

                sendApplicationPanel(guild, member, roleType, channel);
                reply(event, "\u2705 Application created! Check " + channel.getAsMention(), true);
                logEntry("Application Started", member.getEffectiveName(), member.getId(),
                    roleType.replace('_', ' '), "System");
            });
    }

    // ════════════════════════════════════════════════════════════════
    //  LORE BUTTONS (Approve / Reject)
    // ════════════════════════════════════════════════════════════════

    private void handleLoreApprove(ButtonInteractionEvent event, String data) {
        String[] parts = data.split(":");
        if (parts.length < 2) return;
        String applicantId = parts[0];
        String roleType = parts[1];
        Guild guild = event.getGuild();
        if (guild == null) return;

        if (!hasReviewerRole(event.getMember(), roleType)) {
            reply(event, cfg().getMessage("general.no_permission",
                "No permission.", Map.of("required_role", "Reviewer")), true);
            return;
        }
        guild.retrieveMemberById(applicantId).queue(member -> {
            if (member == null) {
                reply(event, "\u274c User not found.", true);
                return;
            }
            try {
                approveApplication(guild, member, roleType, event.getUser().getId(), event.getMember().getEffectiveName());
            } catch (SQLException e) {
                reply(event, "\u274c Database error.", true);
                return;
            }
            reply(event, "\u2705 Approved " + member.getAsMention() + " for **"
                + roleType.replace('_', ' ') + "**.", true);
        }, fail -> reply(event, "\u274c User not found.", true));
    }

    private void handleLoreReject(ButtonInteractionEvent event, String data) {
        String[] parts = data.split(":");
        if (parts.length < 2) return;
        String applicantId = parts[0];
        String roleType = parts[1];
        Guild guild = event.getGuild();
        if (guild == null) return;

        if (!hasReviewerRole(event.getMember(), roleType)) {
            reply(event, cfg().getMessage("general.no_permission",
                "No permission.", Map.of("required_role", "Reviewer")), true);
            return;
        }
        guild.retrieveMemberById(applicantId).queue(member -> {
            if (member == null) {
                reply(event, "\u274c User not found.", true);
                return;
            }
            try {
                denyApplication(guild, member, roleType, event.getUser().getId(), event.getMember().getEffectiveName(), "Rejected via button");
            } catch (SQLException e) {
                reply(event, "\u274c Database error.", true);
                return;
            }
            reply(event, "\u274c Denied " + member.getAsMention() + " for **"
                + roleType.replace('_', ' ') + "**.", true);
        }, fail -> reply(event, "\u274c User not found.", true));
    }

    // ════════════════════════════════════════════════════════════════
    //  ADMIN COMMANDS
    // ════════════════════════════════════════════════════════════════

    private boolean checkAdmin(Member member) {
        if (member == null) return false;
        String roleId = cfg().getRoleId("admin");
        if (roleId == null || roleId.isEmpty()) return member.isOwner();
        Role role = member.getGuild().getRoleById(roleId);
        return role != null && member.getRoles().contains(role);
    }

    private boolean hasReviewerRole(Member member, String roleType) {
        if (member == null) return false;
        String key = roleType.equals("active_lore") ? "protagonist" : "inactive_lore_reviewer";
        String roleId = cfg().getRoleId(key);
        if (roleId == null || roleId.isEmpty()) return member.isOwner();
        Role role = member.getGuild().getRoleById(roleId);
        return role != null && member.getRoles().contains(role);
    }

    private void handleAccept(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member staff = event.getMember();
        if (guild == null || staff == null) return;
        String role = event.getOption("role").getAsString();
        if ("voice".equals(role) || "actor".equals(role)) {
            if (!checkAdmin(staff)) {
                reply(event, cfg().getMessage("general.no_permission",
                    "No permission.", Map.of("required_role", "Admin")), true);
                return;
            }
        } else {
            if (!hasReviewerRole(staff, role)) {
                reply(event, cfg().getMessage("general.no_permission",
                    "No permission.", Map.of("required_role", role.replace('_', ' '))), true);
                return;
            }
        }
        Member target = event.getOption("user").getAsMember();
        if (target == null) { reply(event, "\u274c User not found.", true); return; }

        Role tr = guild.getRoleById(cfg().getRoleId(role));
        if (tr != null && target.getRoles().contains(tr)) {
            reply(event, cfg().getMessage("general.role_already_assigned",
                "Already has **{role_name}**.", Map.of("role_name", tr.getName())), true);
            return;
        }

        try {
            approveApplication(guild, target, role, staff.getId(), staff.getEffectiveName());
        } catch (SQLException e) {
            reply(event, "\u274c Database error.", true);
            return;
        }
        reply(event, "\u2705 Approved **" + role.replace('_', ' ') + "** for " + target.getAsMention() + ".", true);
    }

    private void handleDeny(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member staff = event.getMember();
        if (guild == null || staff == null) return;
        String role = event.getOption("role").getAsString();
        if ("voice".equals(role) || "actor".equals(role)) {
            if (!checkAdmin(staff)) {
                reply(event, cfg().getMessage("general.no_permission",
                    "No permission.", Map.of("required_role", "Admin")), true);
                return;
            }
        } else {
            if (!hasReviewerRole(staff, role)) {
                reply(event, cfg().getMessage("general.no_permission",
                    "No permission.", Map.of("required_role", role.replace('_', ' '))), true);
                return;
            }
        }
        Member target = event.getOption("user").getAsMember();
        if (target == null) { reply(event, "\u274c User not found.", true); return; }
        String reason = event.getOption("reason") != null ? event.getOption("reason").getAsString() : "No reason provided.";
        try {
            denyApplication(guild, target, role, staff.getId(), staff.getEffectiveName(), reason);
        } catch (SQLException e) {
            reply(event, "\u274c Database error.", true);
            return;
        }
        reply(event, "\u274c Denied **" + role.replace('_', ' ') + "** for " + target.getAsMention() + ".", true);
    }

    private void handleAssign(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member staff = event.getMember();
        if (guild == null || staff == null) return;
        if (!checkAdmin(staff)) {
            reply(event, cfg().getMessage("general.no_permission",
                "No permission.", Map.of("required_role", "Admin")), true);
            return;
        }
        Member target = event.getOption("user").getAsMember();
        if (target == null) { reply(event, "\u274c User not found.", true); return; }
        String roleKey = event.getOption("role").getAsString();
        Role r = guild.getRoleById(cfg().getRoleId(roleKey));
        if (r == null) { reply(event, "\u274c Role not configured.", true); return; }
        if (target.getRoles().contains(r)) {
            reply(event, cfg().getMessage("general.role_already_assigned",
                "Already has **{role_name}**.", Map.of("role_name", r.getName())), true);
            return;
        }
        String removeKey = "active_lore".equals(roleKey) ? "inactive_lore" : null;
        assignRole(target, roleKey, removeKey, "Assigned by " + staff.getEffectiveName(), staff.getEffectiveName());
        reply(event, "\u2705 Assigned **" + r.getName() + "** to " + target.getAsMention() + ".", true);
    }

    private void handleDeleteApplication(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member staff = event.getMember();
        if (guild == null || staff == null) return;
        String role = event.getOption("role").getAsString();
        if (!hasReviewerRole(staff, role)) {
            reply(event, cfg().getMessage("general.no_permission",
                "No permission.", Map.of("required_role", role.replace('_', ' '))), true);
            return;
        }
        Member target = event.getOption("user").getAsMember();
        if (target == null) { reply(event, "\u274c User not found.", true); return; }

        try {
            String channelId = plugin.getDatabaseManager().getApplicationChannel(target.getId(), role);
            if (channelId == null) {
                reply(event, cfg().getMessage("general.channel_not_found",
                    "No channel found.", Map.of("username", target.getEffectiveName(),
                    "role_name", role.replace('_', ' '))), true);
                return;
            }
            TextChannel ch = guild.getTextChannelById(channelId);
            if (ch != null) ch.delete().queue();
            plugin.getDatabaseManager().deleteApplicationChannel(target.getId(), role);
            Map<String, Object> app = plugin.getDatabaseManager().getPendingApplication(target.getId(), role);
            if (app != null) {
                plugin.getDatabaseManager().updateApplicationStatus(
                    target.getId(), role, "denied", staff.getId(), "Application deleted by staff");
            }
            logEntry("App Deleted", target.getEffectiveName(), target.getId(),
                role.replace('_', ' '), staff.getEffectiveName());
            reply(event, cfg().getMessage("general.channel_deleted",
                "\u2705 Deleted channel.", Map.of("username", target.getEffectiveName(),
                "role_name", role.replace('_', ' '))), true);
        } catch (SQLException e) {
            reply(event, "\u274c Database error.", true);
        }
    }

    // ════════════════════════════════════════════════════════════════
    //  UTILITY
    // ════════════════════════════════════════════════════════════════

    private void handlePing(SlashCommandInteractionEvent event) {
        reply(event, cfg().getMessage("general.ping_response", "Pong! Discord bot is online."), true);
    }

    private void handleReload(SlashCommandInteractionEvent event) {
        Member member = event.getMember();
        if (member == null) return;
        if (!checkAdmin(member)) {
            reply(event, cfg().getMessage("general.no_permission",
                "No permission.", Map.of("required_role", "Admin")), true);
            return;
        }
        cfg().reloadConfigs();
        logEntry("Config Reload", member.getEffectiveName(), member.getId(), "N/A", member.getEffectiveName());
        reply(event, cfg().getMessage("general.reload_success", "\u2705 Reloaded."), true);
    }

    // ════════════════════════════════════════════════════════════════
    //  SHARED HELPERS
    // ════════════════════════════════════════════════════════════════

    private void approveApplication(Guild guild, Member member, String roleType,
                                      String staffId, String staffName) throws SQLException {
        String roleLabel = roleType.replace('_', ' ').toUpperCase();
        switch (roleType) {
            case "voice" -> assignRole(member, "voice", "voice_applicant",
                "Accepted by " + staffName, staffName);
            case "actor" -> assignRole(member, "actor", "actor_applicant",
                "Accepted by " + staffName, staffName);
            case "inactive_lore" -> assignRole(member, "inactive_lore", "inactive_lore_applicant",
                "Accepted by " + staffName, staffName);
            case "active_lore" -> assignRole(member, "active_lore", "inactive_lore",
                "Accepted by " + staffName, staffName);
        }

        plugin.getDatabaseManager().updateApplicationStatus(
            member.getId(), roleType, "approved", staffId, null);
        deleteAppChannel(member.getId(), roleType);
        deletePanelMessage(member.getId(), roleType);

        logEntry("Approved", member.getEffectiveName(), member.getId(), roleLabel, staffName);
        member.getUser().openPrivateChannel().queue(pc ->
            pc.sendMessage(cfg().getMessage("general.approved_dm",
                "Your **{role_name}** application was approved!",
                Map.of("role_name", roleLabel)))
                .queue(s -> {}, f -> {}), f -> {});
    }

    private void denyApplication(Guild guild, Member member, String roleType,
                                   String staffId, String staffName, String reason) throws SQLException {
        String roleLabel = roleType.replace('_', ' ').toUpperCase();
        plugin.getDatabaseManager().updateApplicationStatus(
            member.getId(), roleType, "denied", staffId, reason);
        deleteAppChannel(member.getId(), roleType);
        deletePanelMessage(member.getId(), roleType);

        logEntry("Denied", member.getEffectiveName(), member.getId(), roleLabel, staffName);
        String reasonText = cfg().getMessage(roleType + ".denial_reason",
            "**Reason:** {reason}", Map.of("reason", reason != null ? reason : "No reason"));
        member.getUser().openPrivateChannel().queue(pc ->
            pc.sendMessage(cfg().getMessage("general.denied_dm",
                "Your **{role_name}** application was denied.\n{reason_text}",
                Map.of("role_name", roleLabel, "reason_text", reasonText)))
                .queue(s -> {}, f -> {}), f -> {});
    }

    private void deletePanelMessage(String discordId, String roleType) {
        try {
            String msgId = plugin.getDatabaseManager().getPanelMessage(discordId, roleType);
            if (msgId != null) {
                String panelId = cfg().getConfigString("channels.applications_panel");
                if (panelId != null) {
                    Guild g = getGuild();
                    if (g != null) {
                        TextChannel ch = g.getTextChannelById(panelId);
                        if (ch != null) ch.deleteMessageById(msgId).queue(s -> {}, f -> {});
                    }
                }
                plugin.getDatabaseManager().deletePanelMessage(discordId, roleType);
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Delete panel message error: " + e.getMessage());
        }
    }

    private void deleteAppChannel(String discordId, String roleType) {
        try {
            String cid = plugin.getDatabaseManager().getApplicationChannel(discordId, roleType);
            if (cid != null) {
                Guild g = getGuild();
                if (g != null) {
                    TextChannel ch = g.getTextChannelById(cid);
                    if (ch != null) ch.delete().queue();
                }
                plugin.getDatabaseManager().deleteApplicationChannel(discordId, roleType);
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Delete channel error: " + e.getMessage());
        }
    }

    private boolean hasRole(Member member, String roleId) {
        if (roleId == null || roleId.isEmpty()) return false;
        Role role = member.getGuild().getRoleById(roleId);
        return role != null && member.getRoles().contains(role);
    }

    private void assignRole(Member member, String roleKey, String removeRoleKey,
                              String reason, String staffName) {
        Guild guild = member.getGuild();
        String addRoleId = cfg().getRoleId(roleKey);
        if (addRoleId == null || addRoleId.isEmpty()) {
            plugin.getLogger().warning("Role not configured: " + roleKey);
            return;
        }
        Role addRole = guild.getRoleById(addRoleId);
        if (addRole == null) {
            plugin.getLogger().warning("Role not found by ID: " + addRoleId);
            return;
        }
        if (member.getRoles().contains(addRole)) return;

        String roleName = addRole.getName();
        String actionLabel = "Role Assigned";

        guild.addRoleToMember(member, addRole).reason(reason).queue(
            s -> {},
            f -> plugin.getLogger().warning("Failed to assign role " + roleName + " to " + member.getId() + ": " + f.getMessage())
        );

        if (removeRoleKey != null) {
            String removeRoleId = cfg().getRoleId(removeRoleKey);
            if (removeRoleId != null) {
                Role removeRole = guild.getRoleById(removeRoleId);
                if (removeRole != null && member.getRoles().contains(removeRole)) {
                    guild.removeRoleFromMember(member, removeRole).reason(reason).queue(
                        s -> {},
                        f -> plugin.getLogger().warning("Failed to remove role " + removeRole.getName() + " from " + member.getId() + ": " + f.getMessage())
                    );
                }
            }
        }

        try {
            plugin.getDatabaseManager().logAction(member.getId(), actionLabel,
                member.getEffectiveName(), roleName, staffName, reason);
        } catch (SQLException e) {
            plugin.getLogger().warning("action_log error: " + e.getMessage());
        }

        String modMsg = cfg().getMessage("general.mod_log_entry",
            "**{action}** | {username} ({discord_id}) | {role_name} | {staff_name}",
            Map.of("action", actionLabel, "username", member.getEffectiveName(),
                   "discord_id", member.getId(), "role_name", roleName, "staff_name", staffName));
        sendModLog(modMsg);

        String notifMsg = cfg().getMessage("notifications.role_assigned",
            "\uD83C\uDFAD **Role Update** | {username} ({discord_id})\n**Role:** {role_name}\n**Action:** {action}\n**Staff:** {staff_name}",
            Map.of("username", member.getEffectiveName(), "discord_id", member.getId(),
                   "role_name", roleName, "action", actionLabel, "staff_name", staffName));
        sendNotification(notifMsg);
    }

    private void logEntry(String action, String username, String discordId,
                           String roleName, String staffName) {
        try {
            plugin.getDatabaseManager().logAction(discordId, action, username, roleName, staffName, null);
        } catch (SQLException e) {
            plugin.getLogger().warning("action_log error: " + e.getMessage());
        }
        String msg = cfg().getMessage("general.mod_log_entry",
            "**{action}** | {username} ({discord_id}) | {role_name} | {staff_name}",
            Map.of("action", action, "username", username, "discord_id", discordId,
                   "role_name", roleName, "staff_name", staffName));
        sendModLog(msg);
    }

    private void sendModLog(String message) {
        String cid = cfg().getConfigString("channels.mod_log");
        if (cid == null || cid.isEmpty()) return;
        Guild guild = getGuild();
        if (guild == null) return;
        TextChannel ch = guild.getTextChannelById(cid);
        if (ch != null) ch.sendMessage(message).queue(s -> {}, f ->
            plugin.getLogger().warning("Failed to send mod-log message: " + f.getMessage()));
    }

    private void sendNotification(String message) {
        String cid = cfg().getConfigString("channels.notifications");
        if (cid == null || cid.isEmpty()) return;
        Guild guild = getGuild();
        if (guild == null) return;
        TextChannel ch = guild.getTextChannelById(cid);
        if (ch != null) ch.sendMessage(message).queue(s -> {}, f ->
            plugin.getLogger().warning("Failed to send notification: " + f.getMessage()));
    }

    private void sendApplicationPanel(Guild guild, Member member, String roleType, TextChannel appChannel) {
        String panelId = cfg().getConfigString("channels.applications_panel");
        if (panelId == null || panelId.isEmpty()) return;
        TextChannel panel = guild.getTextChannelById(panelId);
        if (panel == null) return;

        String uid = member.getId();
        String roleLabel = roleType.replace('_', ' ').toUpperCase();
        String data = uid + ":" + roleType;

        int color = switch (roleType) {
            case "voice" -> 0x57F287;
            case "actor" -> 0xFEE75C;
            case "active_lore" -> 0x9B59B6;
            default -> 0x3498DB;
        };

        net.dv8tion.jda.api.EmbedBuilder eb = new net.dv8tion.jda.api.EmbedBuilder()
            .setTitle(roleLabel + " Application")
            .setColor(color)
            .addField("Applicant", member.getAsMention() + " (" + member.getEffectiveName() + ")", false)
            .setFooter("User ID: " + uid)
            .setTimestamp(java.time.Instant.now());

        if (appChannel != null) {
            eb.addField("Application Channel", appChannel.getAsMention(), false);
        }

        try {
            java.util.List<Map<String, String>> qr = plugin.getDatabaseManager().getQuestionnaireResponses(uid);
            if (!qr.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(qr.size(), 5); i++) {
                    Map<String, String> r = qr.get(i);
                    sb.append("**").append(r.get("question_key")).append(":** ")
                      .append(r.get("response")).append("\n");
                }
                eb.addField("Questionnaire Responses", sb.toString(), false);
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Panel questionnaire fetch error: " + e.getMessage());
        }

        panel.sendMessageEmbeds(eb.build())
            .addActionRow(
                Button.success("panel_approve:" + data, "Approve"),
                Button.danger("panel_deny:" + data, "Deny"),
                Button.primary("panel_approve_reason:" + data, "Approve w/ Reason"),
                Button.secondary("panel_deny_reason:" + data, "Deny w/ Reason")
            ).queue(msg -> {
                try {
                    plugin.getDatabaseManager().savePanelMessage(uid, roleType, msg.getId());
                } catch (SQLException e) {
                    plugin.getLogger().warning("Save panel message error: " + e.getMessage());
                }
            });
    }

    private void handlePanelApprove(ButtonInteractionEvent event, String data) {
        if (!checkAdmin(event.getMember())) {
            reply(event, cfg().getMessage("general.no_permission", "No permission.", Map.of("required_role", "Admin")), true);
            return;
        }
        String[] parts = data.split(":");
        if (parts.length < 2) return;
        String applicantId = parts[0];
        String roleType = parts[1];
        Guild guild = event.getGuild();
        if (guild == null) return;
        guild.retrieveMemberById(applicantId).queue(member -> {
            if (member == null) { reply(event, "\u274c User not found.", true); return; }
            try {
                approveApplication(guild, member, roleType, event.getUser().getId(), event.getMember().getEffectiveName());
            } catch (SQLException e) {
                reply(event, "\u274c Database error.", true);
                return;
            }
            reply(event, "\u2705 Approved " + member.getAsMention() + " for **"
                + roleType.replace('_', ' ') + "**.", true);
            event.getMessage().editMessage("~~" + event.getMessage().getContentRaw() + "~~\n✅ **Approved** by " + event.getUser().getAsMention()).queue();
            event.getMessage().clearReactions().queue();
        }, fail -> reply(event, "\u274c User not found.", true));
    }

    private void handlePanelDeny(ButtonInteractionEvent event, String data) {
        if (!checkAdmin(event.getMember())) {
            reply(event, cfg().getMessage("general.no_permission", "No permission.", Map.of("required_role", "Admin")), true);
            return;
        }
        String[] parts = data.split(":");
        if (parts.length < 2) return;
        String applicantId = parts[0];
        String roleType = parts[1];
        Guild guild = event.getGuild();
        if (guild == null) return;
        guild.retrieveMemberById(applicantId).queue(member -> {
            if (member == null) { reply(event, "\u274c User not found.", true); return; }
            try {
                denyApplication(guild, member, roleType, event.getUser().getId(), event.getMember().getEffectiveName(), "Denied via panel");
            } catch (SQLException e) {
                reply(event, "\u274c Database error.", true);
                return;
            }
            reply(event, "\u274c Denied " + member.getAsMention() + " for **"
                + roleType.replace('_', ' ') + "**.", true);
            event.getMessage().editMessage("~~" + event.getMessage().getContentRaw() + "~~\n❌ **Denied** by " + event.getUser().getAsMention()).queue();
        }, fail -> reply(event, "\u274c User not found.", true));
    }

    private void handlePanelApproveWithReason(ButtonInteractionEvent event, String data) {
        if (!checkAdmin(event.getMember())) {
            reply(event, cfg().getMessage("general.no_permission", "No permission.", Map.of("required_role", "Admin")), true);
            return;
        }
        Modal modal = Modal.create("panel_reason:approve:" + data, "Approval Reason (optional)")
            .addActionRow(TextInput.create("reason", "Reason", TextInputStyle.SHORT)
                .setPlaceholder("Reason for approval (optional)").setRequired(false).setMaxLength(500).build())
            .build();
        event.replyModal(modal).queue();
    }

    private void handlePanelDenyWithReason(ButtonInteractionEvent event, String data) {
        if (!checkAdmin(event.getMember())) {
            reply(event, cfg().getMessage("general.no_permission", "No permission.", Map.of("required_role", "Admin")), true);
            return;
        }
        Modal modal = Modal.create("panel_reason:deny:" + data, "Denial Reason")
            .addActionRow(TextInput.create("reason", "Reason", TextInputStyle.PARAGRAPH)
                .setPlaceholder("Reason for denial").setRequired(true).setMaxLength(1000).build())
            .build();
        event.replyModal(modal).queue();
    }

    private void handlePanelReasonSubmit(ModalInteractionEvent event, String data) {
        String[] parts = data.split(":", 3);
        if (parts.length < 3) return;
        String decision = parts[0]; // "approve" or "deny"
        String applicantId = parts[1];
        String roleType = parts[2];
        String reason = event.getValue("reason") != null ? event.getValue("reason").getAsString() : "No reason";
        Guild guild = getGuild();
        if (guild == null) return;
        guild.retrieveMemberById(applicantId).queue(member -> {
            if (member == null) { reply(event, "\u274c User not found.", true); return; }
            try {
                String staffName = event.getMember() != null ? event.getMember().getEffectiveName() : event.getUser().getName();
                if ("approve".equals(decision)) {
                    approveApplication(guild, member, roleType, event.getUser().getId(), staffName);
                    reply(event, "\u2705 Approved " + member.getAsMention() + " with reason: " + reason, true);
                } else {
                    denyApplication(guild, member, roleType, event.getUser().getId(), staffName, reason);
                    reply(event, "\u274c Denied " + member.getAsMention() + " with reason: " + reason, true);
                }
            } catch (SQLException e) {
                reply(event, "\u274c Database error.", true);
            }
        }, fail -> reply(event, "\u274c User not found.", true));
    }

    // ════════════════════════════════════════════════════════════════
    //  LOOKUP COMMAND
    // ════════════════════════════════════════════════════════════════

    private void handleLookup(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member staff = event.getMember();
        if (guild == null || staff == null) return;
        if (!checkAdmin(staff)) {
            reply(event, cfg().getMessage("general.no_permission",
                "No permission.", Map.of("required_role", "Admin")), true);
            return;
        }
        Member target = event.getOption("user").getAsMember();
        if (target == null) { reply(event, "\u274c User not found.", true); return; }
        String uid = target.getId();

        net.dv8tion.jda.api.EmbedBuilder eb = new net.dv8tion.jda.api.EmbedBuilder()
            .setTitle(cfg().getMessage("notifications.lookup_title", "User Lookup: {username}",
                Map.of("username", target.getEffectiveName())))
            .setColor(0x2ECC71)
            .setThumbnail(target.getEffectiveAvatarUrl())
            .setFooter("Discord ID: " + uid)
            .setTimestamp(java.time.Instant.now());

        try {
            Map<String, String> acct = plugin.getDatabaseManager().getLinkedAccount(uid);
            if (acct != null) {
                eb.addField("Minecraft Account", "**IGN:** " + acct.get("minecraft_ign")
                    + "\n**Linked:** " + acct.getOrDefault("linked_at", "?")
                    + "\n**Filler Assigned:** " + ("1".equals(acct.get("filler_assigned")) ? "Yes" : "No"), false);
            }

            StringBuilder rolesSb = new StringBuilder();
            for (var r : target.getRoles()) {
                if (rolesSb.length() > 0) rolesSb.append(", ");
                rolesSb.append(r.getName());
            }
            eb.addField("Current Discord Roles",
                rolesSb.length() > 0 ? rolesSb.toString() : "None", false);

            java.util.List<Map<String, String>> apps = plugin.getDatabaseManager().getUserApplications(uid);
            if (!apps.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (Map<String, String> a : apps) {
                    sb.append("**").append(a.get("role")).append("** | ")
                      .append(a.get("status")).append("\n")
                      .append("Applied: ").append(a.get("applied_at")).append("\n");
                    if (a.get("reviewed_at") != null) {
                        sb.append("Reviewed: ").append(a.get("reviewed_at")).append("\n");
                    }
                    if (a.get("reviewer_id") != null && !a.get("reviewer_id").isEmpty()) {
                        sb.append("Reviewer: ").append(a.get("reviewer_id")).append("\n");
                    }
                    if (a.get("denial_reason") != null && !a.get("denial_reason").isEmpty()) {
                        sb.append("Reason: ").append(a.get("denial_reason")).append("\n");
                    }
                    sb.append("\n");
                    if (sb.length() > 900) { sb.append("... (truncated)"); break; }
                }
                eb.addField("Application History (" + apps.size() + ")", sb.toString(), false);
            }

            java.util.List<Map<String, String>> actions = plugin.getDatabaseManager().getUserActions(uid, 50);
            if (!actions.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                int count = 0;
                for (Map<String, String> a : actions) {
                    if (count >= 15) { sb.append("... and ").append(actions.size() - 15).append(" more"); break; }
                    sb.append("**").append(a.get("action")).append("**");
                    if (a.get("role_name") != null) sb.append(" -> ").append(a.get("role_name"));
                    sb.append(" | ").append(a.get("created_at"));
                    if (a.get("staff_name") != null && !a.get("staff_name").isEmpty()
                        && !"System".equals(a.get("staff_name")))
                        sb.append(" | by ").append(a.get("staff_name"));
                    if (a.get("details") != null && !a.get("details").isEmpty()) {
                        String d = a.get("details");
                        if (d.length() > 80) d = d.substring(0, 80) + "...";
                        sb.append(" | ").append(d);
                    }
                    sb.append("\n");
                    count++;
                    if (sb.length() > 900) { sb.append("... (truncated)"); break; }
                }
                eb.addField("Action Log (" + actions.size() + ")", sb.toString(), false);
            }

            java.util.List<Map<String, String>> qr = plugin.getDatabaseManager().getQuestionnaireResponses(uid);
            if (!qr.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(qr.size(), 5); i++) {
                    Map<String, String> r = qr.get(i);
                    sb.append("**").append(r.get("question_key")).append(":** ")
                      .append(r.get("response")).append("\n");
                }
                if (qr.size() > 5) sb.append("... and ").append(qr.size() - 5).append(" more");
                eb.addField("Questionnaire Responses (" + qr.size() + ")", sb.toString(), false);
            }

            if (acct == null && apps.isEmpty() && actions.isEmpty() && qr.isEmpty()) {
                eb.addField("No Data",
                    cfg().getMessage("notifications.no_data", "No data found for that user.", Map.of()), false);
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Lookup error: " + e.getMessage());
            reply(event, "\u274c Database error.", true);
            return;
        }

        logEntry("Lookup", target.getEffectiveName(), uid, "N/A", staff.getEffectiveName());
        event.replyEmbeds(eb.build()).setEphemeral(true).queue();
    }

    private String formatDuration(Duration d) {
        long days = d.toDays();
        long hours = d.toHoursPart();
        long mins = d.toMinutesPart();
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (mins > 0) sb.append(mins).append("m");
        return sb.toString().trim();
    }

    private void reply(SlashCommandInteractionEvent event, String msg, boolean ephemeral) {
        event.reply(msg).setEphemeral(ephemeral).queue();
    }

    private void reply(ButtonInteractionEvent event, String msg, boolean ephemeral) {
        event.reply(msg).setEphemeral(ephemeral).queue();
    }

    private void reply(ModalInteractionEvent event, String msg, boolean ephemeral) {
        event.reply(msg).setEphemeral(ephemeral).queue();
    }
}
