# Aetherforge

A Paper plugin for Minecraft **1.21.11** with five legendary weapons, a custom crafting table (the Aetherforge), player heads and a dragon egg that grants extra hearts.

## Installation

1. Put `Aetherforge-1.2.0.jar` into the server's `plugins` folder.
2. Restart the server.
3. In game, run `/aetherforge forge` as an operator and place the Aetherforge.

The server needs Paper 1.21.11 and Java 21.

### Resource pack

`Aetherforge-ResourcePack-1.0.0.zip` is for Minecraft 1.21.11. Players put it into their `resourcepacks` folder and activate it under *Options > Resource Packs*. It is optional: without it, everything looks like the vanilla items.

Only legendary items and the Aetherforge change. Normal netherite swords, axes and crafting tables keep their look, and the Mace has its vanilla texture. Weapons made with an older plugin version get their texture as soon as a player carries them. The pack needs plugin version 1.2.0 or newer.

A placed Aetherforge is covered by an item display that carries the texture. `/aetherforge set aetherforge.custom-look off` removes it. Legendaries do not shimmer; `/aetherforge set general.enchantment-glint on` brings the shimmer back.

The files of the pack are in `resourcepack/`. To build the zip, pack the *contents* of that folder, so that `pack.mcmeta` is at the top level.

### Updating from NovaPlugin

This plugin used to be called NovaPlugin. Stop the server, delete the old `NovaPlugin` jar, add the new one and start the server. Settings, kills, bans and existing items are kept: on the first start the plugin copies `config.yml` and `data.yml` from `plugins/NovaPlugin`.

## The Aetherforge

The Aetherforge is only available by command. With the resource pack it is a white and purple crafting table, without it a normal one. Once placed, it can only be broken in creative mode. Explosions, pistons and mobs cannot destroy it either. `/aetherforge set aetherforge.protect off` turns this protection off.

## Weapons

All weapons are unbreakable, cannot be enchanted further and drop on death. Each one exists only once per server.

| Weapon | Ability | Enchantments |
| --- | --- | --- |
| Heart Blade | Regeneration 3 for 10 seconds after every player kill | Sharpness 7, Looting 3 |
| Stun Axe | Every 5th critical hit on the same player stuns them for 5 seconds. Shields stay disabled 50% longer | Sharpness 7, Efficiency 5, Silk Touch |
| Level Up Blade | Grows stronger with every player kill, see below | Sharpness 7, Looting 3 |
| Battle Axe | An axe with the attack speed of a sword | Sharpness 7, Efficiency 5, Silk Touch |
| Mace | Right click to dash 5 blocks, 10 second cooldown | Wind Burst 1 |

The crit counter of the Stun Axe restarts after 10 seconds without a crit.

### Level Up Blade levels

The effects only work while the blade is held in the main hand.

| Player kills | Effect |
| --- | --- |
| 1 | Strength 1 |
| 3 | Speed 1 |
| 5 | Speed 2 |
| 7 | Strength 2 |
| 9 | Glowing |
| 10 | Weaving |
| 50 | Every further player killed is banned |

A ban ends as soon as the blade's holder dies or loses their progress. Operators cannot be banned.

## Recipes

The recipes only work in the Aetherforge, and the Aetherforge crafts nothing else. Each player head in a recipe must come from a different player. Players drop their head when another player kills them.

**Heart Blade**

| | | |
| --- | --- | --- |
| Player Head | Conduit | Player Head |
| Enchanted Golden Apple | Nether Star | Enchanted Golden Apple |
| Player Head | Breeze Rod | Player Head |

**Stun Axe**

| | | |
| --- | --- | --- |
| Player Head | Heavy Core | Player Head |
| Netherite Ingot | Nether Star | Netherite Ingot |
| Player Head | Breeze Rod | Player Head |

**Level Up Blade**

| | | |
| --- | --- | --- |
| Elytra | Turtle Shell | Block of Netherite |
| Nether Star | Player Head | Silence Armor Trim |
| Echo Shard | Breeze Rod | Heavy Core |

**Battle Axe**

| | | |
| --- | --- | --- |
| Player Head | Rabbit's Foot | Player Head |
| Netherite Axe | Nether Star | Netherite Sword |
| Player Head | Breeze Rod | Player Head |

**Mace:** a Heavy Core with a Breeze Rod directly below it.

## Dragon egg

Anyone with the dragon egg in their inventory has 20 hearts in total.

## Commands

Every command also works with `/nova` instead of `/aetherforge`.

All commands need the `aetherforge.admin` permission, which operators have by default. Every player can use `/aetherforge recipe show`.

| Command | What it does |
| --- | --- |
| `/aetherforge help` | Show all commands |
| `/aetherforge forge [player] [amount]` | Give an Aetherforge |
| `/aetherforge give <player> <weapon>` | Give a weapon |
| `/aetherforge unique status` | Show which weapons are already taken |
| `/aetherforge unique reset <weapon>` | Allow a weapon to be crafted again; the old copy disappears |
| `/aetherforge recipe show [weapon]` | View a recipe |
| `/aetherforge recipe set <weapon> <1-9> <item\|empty>` | Change one slot of a recipe |
| `/aetherforge dash range <blocks>` | Set the dash distance |
| `/aetherforge dash cooldown <seconds>` | Set the dash cooldown |
| `/aetherforge enchant <weapon> <enchantment> <level>` | Change an enchantment; level 0 removes it |
| `/aetherforge progress show\|set\|reset <player> [kills]` | Level Up Blade kills |
| `/aetherforge progressreset <reason> on\|off` | Choose when progress is lost |
| `/aetherforge bans list\|remove\|clear [player]` | Level Up Blade bans |
| `/aetherforge settings [search]` | Show all settings |
| `/aetherforge get\|set\|default <key> [value]` | Read, change or reset a setting |
| `/aetherforge reload` | Reload `config.yml` |

Weapons: `heart-blade`, `stun-axe`, `level-up-blade`, `battle-axe`, `mace`

Reasons for `progressreset`:

| Reason | Meaning | Default |
| --- | --- | --- |
| `drop` | The blade is dropped | off |
| `death` | The player dies | on |
| `owner-change` | Another player gets the blade | on |
| `leave-inventory` | The blade leaves the inventory, e.g. into a chest | off |
| `logout` | The player leaves the server | off |

## Permissions

| Permission | Meaning | Default |
| --- | --- | --- |
| `aetherforge.admin` | All commands | operators |
| `aetherforge.recipes` | View recipes | everyone |
| `aetherforge.ban.exempt` | Cannot be banned by the Level Up Blade | nobody |

## Building

With Java 21 and Maven:

```
mvn package
```

The finished file is then in `target/`.

### With GitHub

The workflow in `.github/workflows/build.yml` builds the plugin on every push. The contents of this folder must sit at the root of the repository, including the hidden `.github` folder.

- **Download the file:** open *Actions* in the repository, open the latest run and download *Aetherforge* at the bottom.
- **Create a release:** push a tag such as `v1.2.0`. The workflow then creates a release with the plugin file attached.
