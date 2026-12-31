# TownTopia changelog

Newest update first. Each section tells what changed since the one below it.

## 0.2.0

Everything since 0.1.6. Raids are now one boss fight, golems have their own job and building, newcomers write to your
village before they move in, and Clerics can save villagers who fall in a fight. Builders, Farmers, Cooks and
Blacksmiths work a lot smarter, and everybody who walks in a village uses the same new pathfinding.

### Before you update

- **Back up your world.** The server and all players need the same version.
- **Raids:** the Toller replaces warbands, hordes, riders and kidnappers. The raid setting at the Mayor and the server
  setting firstRaidDays are gone. Operators, and anyone with cheats on, can stop him with /villager raids off. Without
  cheats, set raidsEnabled to false in the config.
- **Golems:** inside a village, only a Golem Sculptor can make and mend golems. Iron ingots, potions and Clerics no
  longer heal them, and that includes the golems you already have. Set golemsNeedSculptor to false to keep the old way.
- **Jobs and buildings:** 13 jobs and 11 buildings now arrive through the Village Board. Existing villages keep what
  they have.
- **Cook:** a Menu replaces the old number settings. Golden Apples start switched off there.

### New

**The Toller**
- He comes every 10 to 15 days, once your village has six grown villagers. You hear a far bell from noon, and at dusk
  he climbs out of the ground and marches in to his own music.
- His bell makes villagers walk off to him. Hit it while it hangs low to stagger him and wake everyone, or hold right
  click on one villager to wake only that one.
- Two guards at a time attack him. The others fight the dead, who come along if you have many guards.
- Beat him once and he comes back stronger: with a thief who goes for your storage, with more of the dead, and for
  your village's own bell. From then on his hits make your ears ring, and you can't stop his next toll. A shield
  protects you. Win and the next raid is harder, lose and it is easier.
- Cure a cursed villager with a potion of Weakness and a golden apple. It takes two minutes.
- You win emeralds, a golden apple, fame, a feast and his cracked bell for the Town Hall. Break his bell and you also
  get the Hand Bell, which calls every defender to you.
- Bad Omen brings him early.

**Golems**
- The Golem Sculptor builds iron, snow and copper golems in the Golem Workshop. A Druid or Mage wakes them.
- **Iron golems** charge, slam, sweep and throw monsters. They fit through doors, pick a best friend, carry logs for
  Lumberjacks and carry villagers who were struck down out of the fight.
- **Snow golems** don't melt in a village. They sometimes freeze a monster, and they put out fires at buildings and
  fields.
- **Copper golems** bring new tools before the old ones break, take lunch to workers far from storage, collect goods
  from Farmers, Lumberjacks and Miners, and tidy your storage. They turn green over time and need a scrape.
- An iron golem can wear two of seven upgrades, such as an alarm bell, a tower shield or a seat for an Archer. The
  biggest one, the Colossus, takes both places.
- Blacksmiths, Enchanters, Clerics and Bards can help build a golem and give it something extra.
- Delvers can dig up the five pieces of an ancient golem. About every ten days there are golem games.

**Village Board**
- Newcomers write you letters. Build what they ask for, keep a bed free and invite them, and they move in the next
  day. Their job is then open for good, and most of them bring their building to the Mayor's shop. You can also pay
  the Mayor to skip the wait.
- Hire nomads and villagers without a job from the board, or hang a poster for the job you need.
- Villages grow from Hamlet to Town to City, with a feast each time. The Mayor gives you the board for free.

**Saving villagers**
- A villager struck down by a monster now lies on the ground for up to 30 seconds, if a Cleric or a player is near
  enough to help. This works once a day for each villager.
- You can help them up with a golden apple cooked in the village or a healing potion from the Infirmary.
- The new Infirmary has sick beds, and you can order potions there.

**Also new**
- Three dishes: Carrot Soup, Pork Stew and Glazed Carrots.
- Farmers grow nether wart on soul sand, once you plant the first one.
- The three merchants have their own sounds when they lay out and pack up their stall.
- Add-ons can bring their own villager animations.

### Reworked

**Builder**
- A missing block no longer stops the work. Builders carry on with the rest and tell you what is missing, or you press
  "Build without these".
- They smelt stone, glass and bricks and strip logs, on top of what they could already craft.
- Ordered buildings show see-through in the world until they are built.
- They fill the gap under houses on a slope, pour small ponds, and plant pots and crops.
- Put the token in the order and they hang it by the door when they finish. That does not work for the Town Hall,
  Mine, Ranch, Dig Site, Watchtower, Archery Range or Guard Post.
- At the desk you can swap wood and colors, place rows of the same house, build one again or have it taken down.
- They leave your changes to a finished house alone, and get faster and carry more with experience.
- A copied building never copies what is inside chests and other containers.

**Farmer**
- Farmers remember what belongs on every spot, also for sugar cane, nether wart and cocoa. What you plant comes back,
  and crops you clear away stay away.
- They continue your pattern: rows, chessboards, borders, and melons and pumpkins with room for the fruit.
- They notice new fields within seconds and fetch the right seeds.
- They leave pens and houses on a field alone and make no farmland past the village border.

**Cook**
- Cooks make the dish your village needs most, several per trip, and never the one another Cook is already making.
- The Menu shows what each dish is missing. Switch off what you don't want.

**Cleric**
- Clerics throw healing bottles that heal everyone close by, instead of an orb for one, and bandage the hurt. They
  heal players too, unless you switch that off.
- They brew the bottles themselves. Nether wart and melon make them stronger.

**Blacksmith**
- Blacksmiths make what is needed most first, save iron for big pieces and tell you what they are waiting for.
- They mend worn enchanted gear and never melt a tool with a name.

**Walking**
- Villagers, golems, guards, visitors, the Night Peddler and raiders all find their way with the same pathfinding.
- Ten ways of walking, and climbing ladders hand over hand.
- Villagers step aside for you and for each other.

**Windows**
- Right click a building's token to see the room in 3D, who works there and what to improve. Every building except the
  Guard Post has this now, all in one style.
- The Mayor's window is bigger and its Overview simpler.
- Storage is one window with Items, Chests and Orders. Click an item to see which chests hold it.

**Diary**
- The diary only tells what really happened. Villagers write about what you did for them, their family and friends, and
  good and bad days. Ribbons mark the special days, and there are about 2,600 more lines.

**Everyday life**
- About 70 new greetings. Villagers get to know you, and react to rain and thunder.
- New ways to stand, sit, eat and talk, and new moves for Farmers, Clerics and Delvers.
- Villagers climb in and out of bed and sleep in different ways. Guards put their shield, sword and armor beside the
  bed, others their tool or bow.
- Library visitors read together and have more small moves.

**Merchants**
- The visiting merchant pays normal prices from the first visit, no longer double.
- Outbid at his auction, you get the very emeralds you bid back, so village emeralds stay village emeralds.
- He looks for a treasure map in the background, so buying one no longer freezes the server. If he finds nothing, you
  get your emeralds back.
- Selling a raid trophy to the Night Peddler no longer costs fame. A trophy in the Town Hall gives fame for as long as
  it hangs there.

### Quality of life

- More FPS in full villages. Villagers behind walls are no longer drawn.
- They move out of a crowded house by themselves when another one has room.
- Hints only ask for things villagers really use.
- Hiring a nomad follows the same rules as giving a villager a job.
- Guards in armor from other mods show that armor's own look.
- The Mayor's Book warns about a village without a storage room, Ranch pens that are too small, and a Tradesman who may
  sell the food your village needs.
- Handing over or giving up a village names every town that goes with it and asks for a second press.
- Search boxes on the Themes and Projects tabs of the Builder's desk.
- Miners scoop water and lava out of their way at the entrance.
- Standing close to an Enchanter no longer blinds you. Your screen only goes dark if you watch one write, and you or
  the server (enchanterDarkness) can turn that off.
- New client settings: snoring, villagers noticing you, camera shots, camera shake, see-through buildings and the new
  golem moves.
- New server setting deletedVillageBackups: how many backups of deleted villages are kept.

### Fixed

- Leaving a world soon after opening it could hang at "Saving world".
- Builders could shut themselves in, start over or wait for ever.
- Mixed fields got scrambled, and villagers trampled farmland.
- Orders closed before you had taken the goods.
- Golems wandered off, or got stuck in water, ravines and doorways.
- Auction bids could get lost when the merchant or the server was gone before the end.
- The storage window counted only half of a double chest, and a new limit could flip back.
- Deleting a village made the server wait for the backup, and restoring one flooded the chat.
- Diary books of living villagers could be cleaned up.
- Ore moved by a piston no longer counted as placed by a player.
- Paths, bridges and wall walks were taken for tables, so villagers walked around them.
- The Raiding Thief could carry your goods through a portal.
- Eyes didn't close all the way, and glowed when a villager looked down.
- Cuffs slid off the wrist, and skirts and trousers flickered at the knees.

## 0.1.6

### New

**Delver and Dig Site (new job and building)**
- Hang a Dig Site token beside the door or gate of a fenced, walled or roofed yard with a pit inside (at least 20
  tiles, 3 deep), and give a villager a Delver Token. Both are in the Mayor's shop.
- The Delver brushes away the earth layer by layer, cuts the stone below with a pickaxe and hangs its own ladder.
  It digs up seeds, raw ore, bones, sherds, amethyst, music discs, emeralds and now and then a diamond.
- With a crafting table, furnace and grindstone beside the pit it makes bricks, decorated pots and flower pots,
  and grinds spare stone into gravel, sand and flint. You choose what it makes and how much it keeps.
- Right click the token for a 3D view of the pit, how deep to dig, the latest finds and a Collection page of
  everything the village has dug up. "Manage Dig Site" at the Mayor opens it from anywhere.
- Blacksmiths make its brushes and pickaxes, merchants buy its finds, and Druids fill a dug-out pit back up.

**Mini, Mid and Large merchants**
- The visiting merchant is now one of three characters, from poor to rich, picked by the size of your village. Each
  has his own clothes, walk, purse and pet: a cat, a parrot or a fox. /merchantpets off hides the pets for you.
- He hangs up his sign, lays his goods out on rugs at the Merchant Stall and sells them for emeralds. Look at one to
  see its price. One of them is a rare find, different each visit.
- When he leaves he names three goods the next merchant will pay half again as much for.
- The Large merchant offers one fair coin flip a visit. On one visit in three he auctions a legendary item, such as
  an elytra or a trident, and mayors of other villages bid against you. If you are outbid, your emeralds come back.
- His window is redrawn as a market stall.

**Night Peddler**
- Some nights a hooded stranger with a crow sits at the dark edge of a village of five or more. A whisper and a soft
  chime help you find him.
- He sells odd things, such as ominous bottles, murky potions, cursed books, skulls and echo shards, and buys monster
  drops and raid trophies. Selling him a trophy costs the village some fame.
- His Forged Letter can talk a merchant into better prices, or worse ones if the merchant sees through it.
- Guards who keep spotting him drive him off. If hardly anyone buys from him, he may tip off raiders.
- Server setting nightPeddler turns him off.

**Raiding Thief**
- Only this new raider steals now; the others just fight. He comes with Bad Omen raids and with every warband after
  the first, sneaks to your storage, fills a bag and runs.
- Kill him and everything goes back into the chests it came from. All thieves of a raid together take a small part
  of your storage at most.

**A livelier Tavern**
- Guests hold tankards, sip, tell stories, toast each other, clap for the band, lean on the bar, arm wrestle and play
  dice. Others watch and react, and some raise a tankard when you walk in.
- More guests fit: they also stand together in groups where there is open floor.
- Right click the Tavern token for the room in 3D, tips on what it is missing, tonight's guest list and which note
  block is the stage. Hanging the token also lists what a tavern uses.
- Visitors sleep in the guest beds of every working tavern, not only the first one.

**Mayor's Book**
- A free book from the Mayor's Overview for the owner, Officers and Friends. Right click it, or press I, to open the
  Mayor's window anywhere in your village. Buying things still needs a visit to the Mayor.
- It gets a yellow mark when something new is wrong, and "Show me" outlines the villager or building in the world.
- Its Guide tab ticks off your first steps in the real village and shows the next ones. This replaces the tip in chat
  when you join.

**Several towns in one realm**
- The owner can buy a Charter from the Mayor and hang it in a new Town Hall to found a second town. Towns of one realm
  share emeralds, tokens and goods, and prices count them all.
- Server setting maxRealmTowns (3 to start with; 1 turns Charters off).

**Storage overview and Discard Bin**
- The storage window opens on a new Overview: every item with its count, how full the rooms are, and a search box.
- Click an item to set the most the village should keep. Extras go into a Discard Bin (barrel + lava bucket) at dawn
  and are thrown away the next dawn, so you have a day to take them back.

**Village size**
- /village size shows your village's border, and /village size <chunks> makes it bigger or smaller. A bigger border
  never reaches into another village, and a smaller one never leaves a building outside.
- The land lock stays at the standard 9 chunks at most. Your buildings further out are locked too, and the Land tab
  and map mods show both areas.
- Server settings villageSizeMin and villageSizeMax (5 and 12 to start with).

**Deleting a village (server operators)**
- /village delete asks for a code, counts down and writes a backup first. It removes the village, its villagers and
  tokens; blocks, chests and animals stay. /village delete restore puts it back.
- Server setting villageDelete turns it off.

**Trapdoors over ladders and stairs**
- Villagers open a shut trapdoor on their way and shut it behind them. They wait while someone stands on it.
  Iron trapdoors are left alone.

**New looks**
- Guards and captains wear armor that fits their theme, in every material. Choose it on the new Armor page of the
  Mayor's Theme tab.
- The Modern theme now has outfits for every job, most of them with two different looks.

**Also new**
- The Enchanter's book does not like to be watched. Stand close while it writes, if you dare.
- A search box on the TownTopia creative tab, and one on the Logs tab for operators.
- A Credits page behind the poppy button in the Mayor's window.

### Changed

**New animations**
- Guards and captains fight with real sword moves: cuts, thrusts, a wide sweep, a kick, and shields that block and
  bash. Damage and speed are the same.
- Lumberjacks have nine different chops, and Miners one solid swing with cracks and chips on every hit.
- Cooks, Blacksmiths, Butchers, Ranchers, Builders, Druids, Enchanters, Teachers and Tradesmen have new moves for the
  work they are really doing, with matching sounds.
- Tools are the size they are in a player's hand and are held like a player holds them. Ingredients and goods in
  villagers' hands are the real items.
- Villagers who talk act out what they are saying, and the listener reacts. Now and then they shake hands, high five
  or hug.
- Library visitors take a book from the shelf, react to what is in it and put it back.

**Jobs**
- Builder: reaches blocks up to 16 away, so high ceilings and towers get finished. It walks closer first and only
  throws blocks when it has to.
- Druid: mines and crops grow back faster, trees take longer, and nothing appears while someone is standing there.
- Rancher: every egg comes with a feather, until 64 are in storage. Pens need at least 24 tiles; smaller ones stop
  until you make them bigger.
- Butcher: a kill gives more as the Butcher levels up, twice as much at level 100.
- Miner: ore placed by a player gives nothing, so silk-touched ore can't be mined over and over. The same goes for
  Delvers. Server setting placedOreGivesNothing turns this off.
- Enchanter: reads at the library shelves while it waits for lapis or books.
- Tradesman: "Food to keep per villager" can go down to 0.
- Stock tab: order limits count per maker instead of per village, and Enchanters take 16 book orders (was 8).

**Diary**
- The Diary tab is bigger. Every adult has a lasting character, such as Foodie, Worrier, Joker or Gossip, and about
  2,000 new wordings keep lines from coming back too soon.
- It sums up the day's work, and sometimes adds a memory, a dream or a joke.

**Everything else**
- Villages can grow past 64 villagers. Free beds are the only limit now.
- Pianos and piano benches are for everyone: craft them in all 11 woods or take them from the creative tab.
- Map mods: no more pins for starving villagers, and on Xaero's the village markers show on the World Map only.
- The Lumberjack's tree list shows a mod's proper name.
- The Merchant Stall and Tavern tokens have clearer pictures.
- The message about travelers entering the tavern shows on three evenings, then stops.

### Fixed

- A whole village could freeze for good, or the game could close with a merchant visiting, when a villager's
  destination vanished while it was planning its route.
- Raiders no longer get stuck outside: raids start where they can really walk in, raiders give up on targets they
  can't reach, and one lost raider no longer holds up a Bad Omen raid.
- Looking at a hanging wire from Create: Power Grid no longer crashes the game.
- A starving villager hiding from a monster eats its food instead of running back and forth. A monster that has stood
  still for 30 seconds no longer keeps everyone inside (server setting ignoreStillMonsters).
- Two Blacksmiths no longer stand inside each other or make the same missing tool twice, and two Enchanters no longer
  use one table. Extra workers wait their turn or do something else.
- Butchers no longer wait in the doorway with a wide animal or put a lead on through the fence.
- Farmers: one walled-in field no longer stops work on the others, crops are remembered after a restart, and modded
  farmland stays as it is while you are away. Smaller lag spikes while they work.
- Buildings with an upper floor wider than the ground floor keep that whole floor.
- Villagers no longer stand on tables and counters, and walk around them where they can. The tavern band has a free
  block for each bard.
- Merchants and nomads no longer walk around in a sitting pose after a night at camp.
- The recipe book moves village items into the crafting grid.
- Owners can claim their own village's land on the Diorama claims map.
- The Builder desk shows a cut-off order status in full when you hover it.
- London and Rustic villagers really close their eyes when they blink or sleep.
- Villagers no longer keep a white outline after being stuck.
- Sleeve edges no longer smear across the elbow when some villagers bend their arms.

## 0.1.5

### New

**See what villagers are making**
- While a villager crafts, the item floats in a bubble above its crafting table, anvil, furnace, smoker or other
  station, and stays a few seconds after it is made.
- Blacksmith, Cook, Builder, Enchanter, the miner's torches, the archer's arrows and bows, tool crafting, bread
  and the farmer's composter.
- Only you see it. Turn it off with showCraftingBubbles in the client config.

**Works with other mods (all optional, TownTopia runs fine without them)**
- Map mods: villages show on Diorama, Xaero's Minimap and World Map, and JourneyMap: the village's land as an
  outline, a bell icon with the owner and how the village is doing on hover, icons for your buildings (who lives and
  works there), and villager job icons. Pins for raids, for a villager found with "Locate villager", and on starving
  villagers. You see your own villages and the ones you have walked into. Each part can be switched in the configs.
- Waystones: once a village's Town Hall is built, a waystone named after the village ("Village of Everton (Alex)")
  is placed next to its bell and unlocked for its owner, officers and friends. Waystones on a village's land are
  open to everyone but Hostile players; switch that off and the new "Use waystones" row on the Mayor's
  Land > Rights page decides instead.
- Jade, WTHIT and The One Probe: looking at a villager or nomad shows its job and level, health, what it is doing,
  trained jobs for nomads, and warnings (no bed, stuck). Looking at a building token in an item frame shows the
  building and whether it works, and why not. Every line can be switched on or off in the client config.

**Bad Omen raids need the village's permission**
- In a village someone owns, only players its new "Bring Bad Omen raids" row allows (Mayor > Land > Rights:
  Owner, Officers and Friends to start with) can start a Bad Omen raid there. Minecraft's own raid, started just
  outside the border, is stopped the same way.
- Anyone else keeps their Bad Omen and is told why. Villages nobody owns are unchanged.
- Server setting badOmenNeedsRight turns it off.

**Villager Diary**
- The villager window has two tabs above it: Profile (the window as before) and Diary.
- The Diary is a book written in the villager's own words, one page per day, from waking up to going to bed.
  Turn the folded page corners to read earlier days.
- Each day is split into Morning, Afternoon, Evening and Night, with one entry per thing that happened.
  Hover an entry to see when it happened.
- It writes what it ate, who it talked with and who it met for the first time, its work and what it brought
  to storage, where it went in the evening and why ("The tavern, my usual."), village news it was there for
  (a death, a newcomer, the raid horn, a won raid, a finished building, a merchant arriving), and a last
  thought at bedtime.
- Every villager writes in its own voice, from its personality: hard workers, easygoing ones, chatty ones,
  quiet ones, quick ones, steady ones and children all word things differently.
- About 1,850 different wordings, shuffled per villager and per day, so the same villager does not repeat
  itself every day and neighbours in a big village rarely write the same line.
- Each villager has little habits of its own that stay with it: a pet phrase, a morning greeting, a bedtime
  sign-off, and how wordy it is.
- Lines mention what really happened that day: "Back to the trees. 14 oak logs so far.", "Third meal today.",
  "Slept in a bit.", "Worked till dark."
- The day's mood colours the words: glum after trouble, brighter after good news. Each page gets a short
  title, like "A rainy day", "Raid day" or "A day of new faces".
- When something is wrong, the villager says so in its own words and asks plainly for help, for example
  "Could someone put a hoe in storage?", with the item's picture. Hover it for the full fix.
- The right page shows Right now (what the villager is doing, or what is wrong and the step to fix it) and
  Tonight (work until when, evening plans, bedtime). Older pages show a short summary of that day and its haul.

**Villagers say why they aren't working**
- Next to the job in the villager window: why it isn't working right now. Grey = fine (for example
  "Others have it covered"), gold = waiting on you, red = something is broken. Hover for the exact fix.
- Every job has its own reasons, for example:
  - Farmer: No farmland, Needs seeds, Needs a hoe, Crops are growing, Can't reach work.
  - Miner: Needs a Mine, Needs a pickaxe, Mine is paused, Mine is dug out.
  - Cook: Needs a Kitchen, No ingredients, Shelves are stocked.
  - Blacksmith: Needs a Forge, Nothing to forge.
  - Lumberjack: Needs an axe, Storage is full. Guards, archers, mages: Off shift.
  - Shared: Needs an axe / pickaxe / hoe / shovel, Work is switched off, No workplace.
- When one item is missing, the reason names it with its icon ("Needed: Carrots").

**Logs tab for server operators**
- Operators get a third tab, Logs: a live "Now" line (job, activity, thought, food, mood, health, place)
  and the villager's last 300 log lines, with Refresh and Copy buttons. Other players never see it.

**Village border on/off switch**
- Mayor window > Settings > Performance > This computer has a new "Village border" row. Off hides the blue
  wall at village edges, for you only, straight away, and it stays off after a restart. On by default.

### Changed

**Tidier Mayor Overview**
- The top is its own box: the village name, with the owner and how old the village is under it, and Customise
  beside them. Hover it for the full founding date.
- The Villagers, Buildings, Land and Raids won cards are one line each, two to a row: icon, name, and the number
  at the end. Villagers has a clearer icon.
- Lately now shows as many recent events as fit, down to the bottom of the window, instead of only three.

**Intelligence only comes from books and school**
- Villagers no longer get smarter just by working or chatting (that used to push everyone toward 50 on its
  own, even with no Library or School). Intelligence they already have is kept.
- The Library now teaches 0.5 to 0.6 Intelligence per evening visit (was at most 0.2).
- Everyone in the Library reads now: browsers look over a shelf or two and then read (in a chair, or standing
  at the shelf when every chair is taken); villagers who sit and watch open a book after 10 to 15 seconds.
- Children still learn at School, from homework and for school days missed while you were away.
- The Library join tip now says books are the only way to make villagers cleverer.

**Diary files**
- Villager diaries are saved inside each world (world/dynamicvillages/diaries/) instead of the game folder,
  stay under about 1 MB each, and are deleted after 14 days unused. The old villager-diaries folder in the
  game folder is cleaned up on start. Diary files are released when the server stops, so a world can be
  moved or deleted while the game runs.

### Fixed

- Farmers no longer start work, find nothing and wander off every 20 seconds when all the waiting work is
  taken by other farmers or out of reach (for example a fenced-off field). They check again once a minute
  and do other things in between.
- Lumberjacks no longer mistake a tree with a lantern, chain or hanging sign under a branch for something
  else: the decorated tree is left standing.
- The Butchery window's Checks line is now translated.
- With shaders (Iris) on, the village border no longer shows a stray copy in the wrong place.
- New buildings in a big village no longer fail as "too large" because the scan counted other buildings' floors.
- Generated villages get the full 19x19 chunk border, like villages founded by hand (was 13x13). Older generated
  villages grow on world load, only where that touches no other village.
- Miners use the village's stored torches before crafting new ones, and gravel or sand above a dug block no
  longer falls on them.
- Farmers replant the same crop that grew on each tile.
- Lumberjacks take a branch that rests on a bee nest, and put the apples they collect in storage instead of
  carrying them all as lunch.
- Ranch: an animal leaning on the fence counts on the side it stands, and ranch and range tokens find a gate up
  to two blocks from their post.
- A lead held by a villager never drops a lead item.
- Storage rooms no longer count containers on the floor above.
- Village names: an operator-set founding date shows the same day for every player, whatever their time zone;
  Customise always answers (it says when you are too far from the Mayor); a generated name never matches a
  custom "Village of X"; turning welcome lines off and on no longer greets everyone already inside a village.
- Big servers: the village names list and the villages sent to map mods go in parts, so they can't go over the
  packet size limit and kick players.
