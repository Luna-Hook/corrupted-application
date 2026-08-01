# CorruptedLinkPlugin

> [!WARNING]
> **BETA:** This project is still in beta. Test it outside production and back up server data before deployment.

Maintained by Luna Hook.

A single Paper Minecraft plugin that bridges Discord and Minecraft. Handles **account linking**, **role progression**, **applications**, and **staff management** — all from one JAR.

No separate Discord bot needed — the plugin runs its own Discord bot using JDA internally.

---

## How It Works

```
┌─────────────────────────────────────────────────────┐
│               Minecraft Server (Paper)               │
│                                                      │
│   ┌─────────────────────────────────────────────┐   │
│   │         CorruptedLinkPlugin.jar               │   │
│   │                                               │   │
│   │  ┌─────────────┐  ┌──────────────────────┐   │   │
│   │  │  Minecraft   │  │  Discord Bot (JDA)    │   │   │
│   │  │  Commands    │  │  - Slash commands     │   │   │
│   │  │  - /link     │  │  - Application mgmt   │   │   │
│   │  │  - /mping    │◄►│  - Channels/roles     │   │   │
│   │  │  - /mreload  │  │  - DMs + Modals       │   │   │
│   │  └──────┬───────┘  └──────────┬────────────┘   │   │
│   │         │                      │                │   │
│   │         └────── SQLite ────────┘                │   │
│   │               (bot.db)                          │   │
│   └─────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────┘
```

---

## Role Tiers

| Tier | Role | Requirements | How to Get |
|------|------|-------------|------------|
| 1 | **Filler** | Link Discord + Minecraft | Auto on `/link` completion |
| 2 | **Voice** | Filler + age verify (13+) | `/apply voice` → staff promote |
| 3 | **Actor** | Voice + 7-day membership | `/apply actor` → staff promote |
| 4 | **Inactive Lore** | Actor + application → Reviewers | `/apply inactive_lore` → approve |
| 5 | **Active Lore** | Must be Inactive Lore first | `/apply active_lore` → Protagonist approve |
| 6 | **Lore+** | Manual only | `/assign lore+` by Lore+ Admin |

---

## Setup

### 1. Install

Drop `CorruptedLinkPlugin-1.1.0.jar` into your server's `plugins/` folder and restart.

### 2. Create Roles in Discord

Create these roles in your Discord server (names are up to you):

| Config Key | Example Name |
|---|---|
| `roles.filler` | `Filler` |
| `roles.voice` | `Voice` |
| `roles.voice_applicant` | `Voice Applicant` |
| `roles.actor` | `Actor` |
| `roles.actor_applicant` | `Actor Applicant` |
| `roles.inactive_lore` | `Inactive Lore` |
| `roles.inactive_lore_applicant` | `Inactive Lore Applicant` |
| `roles.active_lore` | `Active Lore` |
| `roles.inactive_lore_reviewer` | `Inactive Lore Reviewer` |
| `roles.protagonist` | `Protagonist` |
| `roles.lore_plus` | `Lore+` |
| `roles.lore_plus_admin` | `Lore+ Admin` |
| `roles.admin` | `Admin` (for `/promote` and `/reload`) |

### 3. Configure

On first run, the plugin creates `plugins/CorruptedLinkPlugin/`. Edit these files:

**`config.yml`** — add your Discord bot token, guild ID, and all role/channel IDs:
```yaml
discord:
  token: "YOUR_BOT_TOKEN"        # From https://discord.com/developers/applications
  guild_id: "YOUR_GUILD_ID"      # Right-click server → Copy ID
roles:
  filler: "123456789012345678"   # Right-click each role → Copy ID
  ...
channels:
  mod_log: "123456789012345678"  # Channel for all log messages
minecraft:
  server_ip: "play.example.com"  # Shown in linking instructions
```

**`messages.yml`** — customize every user-facing message and prompt.

After editing, run `/mreload` in-game to pick up changes.

### 4. Invite the Bot

Use the Discord Developer Portal to generate an OAuth2 invite URL with these permissions:
- `Manage Roles`
- `Manage Channels`
- `Send Messages` + `Embed Links`
- `Read Message History`
- `Manage Messages`
- `Use Slash Commands`

Invite the bot to your server. It must have all roles **above** the roles it needs to assign in the role list.

---

## Commands

### Discord Slash Commands

| Command | What it does | Who can use |
|---|---|---|
| `/link` | Start Discord-Minecraft account linking | Everyone |
| `/apply voice` | Age verification (13+) | Must have Filler |
| `/apply actor` | Actor role application | Must have Voice, 7d+ member |
| `/apply inactive_lore` | Inactive Lore application | Must have Actor |
| `/apply active_lore` | Active Lore application | Must have Inactive Lore |
| `/promote <user> <role>` | Promote to Voice/Actor | Admin role |
| `/accept <role> <user>` | Approve lore application | Inactive Lore Reviewer / Protagonist |
| `/deny <role> <user> [reason]` | Deny lore application | Inactive Lore Reviewer / Protagonist |
| `/assign <user> <role>` | Assign Lore+ | Lore+ Admin |
| `/delete_application <role> <user>` | Remove an application channel | Inactive Lore Reviewer / Protagonist |
| `/ping` | Check bot is online | Everyone |
| `/reload` | Reload config + messages | Admin role |

### Minecraft Commands

| Command | What it does | Permission |
|---|---|---|
| `/link <code>` | Complete account linking | Everyone |
| `/mping` | Check plugin + Discord status | Everyone |
| `/mreload` | Reload config + messages | `corruptedlink.reload` (op) |

---

## Application Flow

**Linking:** `/link` on Discord → DM with code + questionnaire → `/link CODE` in Minecraft → auto-assigns Filler role

**Voice:** `/apply voice` → DM age confirm → Yes → staff promotes

**Actor:** `/apply actor` → checks 7d membership → auto-assigns Actor Applicant → staff promotes

**Lore:** `/apply inactive_lore` or `/apply active_lore` → creates private channel with questions + Approve/Reject buttons → channel auto-deleted on decision

- 3-day cooldown after any denial
- Only one pending applicant role at a time
- All actions logged to mod-log channel

---

## File Structure

```
plugins/
└── CorruptedLinkPlugin/
    ├── config.yml         ← All config (token, IDs, settings)
    ├── messages.yml       ← All messages (customize freely)
    └── bot.db             ← SQLite database (auto-created)
```

---

## Troubleshooting

| Problem | Fix |
|---|---|
| Bot not responding | Check `discord.token` in config.yml |
| Commands not showing | Right-click server → Copy ID → set `discord.guild_id` |
| Roles not assigned | Drag bot role above all assignable roles |
| Can't create channels | Bot needs `Manage Channels` permission |
| `/link` code invalid | Code expires after 24h — run `/link` again |
| Linking not working | Both Discord bot + Minecraft plugin must be running |
| Plugin won't load | Server logs will show the error — check console |
