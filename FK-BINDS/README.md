# FK BINDS

FK BINDS is a Java 21 + JDA Discord bot starter for Roblox group-rank role binding.

## Included
- `/bindgroup groupid:<Roblox group ID>`: reads the group's Roblox ranks and automatically binds each rank to a Discord role with the same name (case-insensitive).
- `/verify username:<Roblox username>` and `/verifyconfirm`: verifies ownership by asking the user to place a one-time code in their Roblox profile description.
- `/sync`: syncs your own Discord roles against every bound group.
- `/bindings`: lists configured groups and rank-to-role bindings.
- `/unbindgroup groupid:<ID>`: removes one group's bindings.
- `/whois user:@member`: shows a linked Roblox account.
- Automatic rank checks every 5 minutes.

## Requirements
- Java 21
- Maven 3.9+
- A Discord application/bot with the `bot` and `applications.commands` scopes.
- Bot permissions: Manage Roles, View Channels, Send Messages, Use Application Commands.
- Move the bot's highest role above the roles it must manage.
- Enable Server Members Intent in the Discord Developer Portal.

## Setup
1. Create a Discord application at https://discord.com/developers/applications and add a bot.
2. Invite it with the scopes and permissions above.
3. Copy `.env.example` to `.env` and put the bot token in `DISCORD_TOKEN`.
4. Optionally set `TEST_GUILD_ID` to your test server ID.
5. Run:
   ```bash
   mvn clean package
   java -jar target/fk-binds-1.0.0.jar
   ```
6. In Discord, run `/bindgroup groupid:<your group ID>`.

The bot creates its SQLite database in `data/fkbinds.db`.

## Important behavior
- Matching is exact apart from capitalization and leading/trailing spaces.
- If a Discord role does not exist, that Roblox rank is skipped; FK BINDS does not create Discord roles automatically.
- FK BINDS only removes roles that it previously bound for the relevant Roblox group.
- Users must complete Roblox profile-description verification before `/sync` can manage their roles.
- The five-minute background sync needs the bot to remain online.
- Discord role hierarchy and Manage Roles permissions still apply.

## Security
Never share your bot token. If it leaks, reset it in the Discord Developer Portal immediately.
The verification code is temporary and should be removed from the Roblox profile after verification.
