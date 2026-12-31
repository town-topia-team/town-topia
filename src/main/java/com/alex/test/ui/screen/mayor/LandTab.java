package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.network.MayorTradePayloads;
import com.alex.test.ui.screen.mayor.MayorLayout.Box;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.claims.ClaimRank;
import com.alex.test.village.claims.ClaimRights;
import com.alex.test.village.claims.LandGuard;
import com.alex.test.village.claims.LandView;
import com.alex.test.village.claims.VillageClaims;
import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.alex.test.ui.screen.mayor.MayorLook.*;

/**
 * The Land tab (village claims): Map, People, Rights and Protection, picked with the buttons on top.
 * <ul>
 * <li>Map (round 3, look only): the village's square and the land round it (the Town Hall, you, the gold edge,
 *     neighbour villages), the owner and the land's size. The ground is read from the chunks this game has loaded,
 *     again every 2 s.</li>
 * <li>People (round 4): the owner and the listed players with their ranks. The owner adds players (online ones with
 *     one click, anyone by typed name), changes ranks, takes people off, hands the village over or gives it up; the
 *     server checks and answers with the new list ({@code MayorStatsMenu.applyPeopleResult}). Others only look.</li>
 * <li>Rights (round 9): the grid of what each rank may do here ({@link ClaimRights}). The owner switches Officer,
 *     Friend and Visitor; Owner (all yes) and Hostile (all no) are fixed. Answered as a People change. Others look.</li>
 * <li>Protection (round 10): the village's land guards ({@link LandGuard}: explosions, fire, endermen), on by
 *     default; the owner turns each on or off. Answered as a People change. Others look.</li>
 * </ul>
 * Everything but the ground is the Mayor's opening data ({@link LandView}).
 */
final class LandTab extends MayorPart {

    enum Section { MAP, PEOPLE, RIGHTS, PROTECT }

    /** Space round the map and between the map and the column beside it. */
    private static final int GAP = 6;
    /** The column beside the map never gets narrower than this; the map shrinks first. */
    private static final int SIDE_MIN_W = 112;
    /** A card beside the map: its lines this far apart, and the space round them. */
    private static final int CARD_LINE = 11;
    private static final int CARD_PAD = 7;
    private static final int MAP_BUTTON_H = 16;
    private static final int LINE_H = 11;
    /** A People row's face, name and buttons stand in this height, in the middle of the row. */
    private static final int ROW_H = 20;
    private static final int ROW_STEP = 22;
    private static final int RANK_BUTTON_W = 58;
    private static final int REMOVE_BUTTON_W = 50;
    private static final int ADD_ROW_BUTTON_W = 40;
    private static final int SMALL_BUTTON_H = 14;
    /** The owner's controls under the list: the typed name and its Add, then Hand over and Give up. */
    private static final int ADD_NAME_W = 60;
    private static final int CONTROL_H = 18;
    /** A second click on Hand over or Give up within this many ticks does it. */
    private static final int CONFIRM_TICKS = 60;
    /**
     * Realms: the server names the other towns at the first click and waits {@link VillageClaims#REALM_CONFIRM_TICKS}
     * for the second; the button stays armed a little less, so the second click never comes after the server forgot.
     */
    private static final int REALM_CONFIRM_TICKS = VillageClaims.REALM_CONFIRM_TICKS - 20;
    /** The Rights grid: its rank words on top, the act column at least this wide, the rank columns at most this. */
    private static final int GRID_HEADER_H = 12;
    private static final int GRID_LABEL_MIN = 96;
    private static final int GRID_COL_MAX = 48;
    private static final int GRID_CELL_W = 34;
    /**
     * The Protection page: a Settings-style row per guard (icon, title, one line, On/Off at the right), as tall as the
     * page allows, GAP apart. Icon and button sit the same 6 in from each side.
     */
    private static final int GUARD_EDGE = 6;
    private static final int GUARD_TEXT_X = 28;
    private static final int GUARD_BUTTON_W = RULE_TOGGLE_W;
    private static final int GUARD_BUTTON_H = 18;
    /** The grid's columns, left to right. */
    private static final List<ClaimRank> GRID_RANKS = List.of(ClaimRank.OWNER, ClaimRank.OFFICER, ClaimRank.FRIEND,
            ClaimRank.VISITOR, ClaimRank.HOSTILE);

    private Section section = Section.MAP;
    /** Where "Open the village map" was drawn last. */
    private Box mapButton = new Box(0, 0, 0, 0);
    private int ticks;
    /** The listed player picked for Hand over; null for none. */
    @Nullable private UUID picked;
    /** Hand over / Give up was clicked once and waits for the second click until this tick (0 = not waiting). */
    private int handOverUntil;
    private int giveUpUntil;
    /** A change was sent; until its answer (or {@link #WAIT_TICKS}) the line under the list says so. */
    private boolean waiting;
    private int waitingSince;
    /** The page that sent the last change: its answer shows only there. */
    @Nullable private Section replyPage;
    /** No answer in 5 s (window too far from the Mayor, say): the buttons work again. */
    private static final int WAIT_TICKS = 100;
    private int seenLandChanges;
    /** The typed name, kept here because a window resize makes a new box ({@link #makeNameBox}). */
    private String typedName = "";
    @Nullable private EditBox nameBox;

    /** One line of the People list. */
    private enum Kind { OWNER, MEMBER, HEADER, ONLINE, NOTE }

    private record Row(Kind kind, @Nullable UUID id, String name, ClaimRank rank) {}

    final CardList peopleList = new CardList(1, ROW_STEP) {
        @Override public boolean shown() { return screen.tab() == MayorStatsScreen.Tab.LAND && section == Section.PEOPLE; }
        @Override Box area() {
            return new Box(innerX(), top() + pageY(), innerW(), Math.max(ROW_STEP + 2, listBottom() - pageY()));
        }
        @Override int size() { return rows().size(); }
    };

    LandTab(MayorStatsScreen screen) {
        super(screen);
    }

    /** The tab was clicked open: read the ground again on the next frame. */
    void opened() {
        screen.map().refresh();
    }

    /** While the tab shows. */
    void tick() {
        ticks++;
        screen.map().tick();
    }

    // ---------------------------------------------------------------------
    // Who is looking
    // ---------------------------------------------------------------------

    @Nullable
    private static UUID me() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null ? player.getUUID() : null;
    }

    /** The owner looking at their own village: the People page has its buttons. */
    private boolean manages(LandView land) {
        UUID me = me();
        return me != null && me.equals(land.ownerId());
    }

    /** The typed-name box shows: People page, and the owner looking. */
    boolean nameBoxShown() {
        LandView land = menu.land();
        return section == Section.PEOPLE && land != null && manages(land);
    }

    EditBox makeNameBox() {
        EditBox box = new EditBox(font, innerX(), top() + pageY(), 100, CONTROL_H,
                Tr.c("screen.dynamicvillages.mayor.land.name_box", "Player name"));
        box.setHint(Tr.c("screen.dynamicvillages.mayor.land.name_hint", "Type a player's name..."));
        box.setMaxLength(16);
        box.setValue(typedName);
        box.setResponder(value -> typedName = value);
        nameBox = box;
        return box;
    }

    // ---------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        LandView land = menu.land();
        if (menu.landChanges() != seenLandChanges) {
            seenLandChanges = menu.landChanges();
            waiting = false;
            // Realms: the server named the towns that go too and waits for the second click.
            VillageClaims.PeopleReply reply = menu.peopleReply() < 0 ? null
                    : VillageClaims.PeopleReply.byIndex(menu.peopleReply());
            if (reply == VillageClaims.PeopleReply.REALM_HAND_OVER_CONFIRM) handOverUntil = ticks + REALM_CONFIRM_TICKS;
            if (reply == VillageClaims.PeopleReply.REALM_GIVE_UP_CONFIRM) giveUpUntil = ticks + REALM_CONFIRM_TICKS;
            // Only once it went through: when the server asks again, the second click still needs to know who gets it.
            if (reply == VillageClaims.PeopleReply.HANDED_OVER) picked = null;
        }
        if (waiting && ticks - waitingSince > WAIT_TICKS) waiting = false;
        if (land == null) {
            Box body = layout().body().moved(left(), top());
            drawEmpty(graphics, body.x(), body.y(), body.w(), body.h(),
                    Tr.s("screen.dynamicvillages.mayor.land.no_land", "This village has no land yet"));
            return;
        }
        for (Section each : Section.values()) {
            drawBarButton(graphics, sectionButton(each), null, sectionLabel(each, land), section == each, mouseX, mouseY);
        }
        switch (section) {
            case MAP -> renderMapPage(graphics, land, mouseX, mouseY);
            case PEOPLE -> renderPeoplePage(graphics, land, mouseX, mouseY);
            case RIGHTS -> renderRightsPage(graphics, land, mouseX, mouseY);
            case PROTECT -> renderGuardsPage(graphics, land, mouseX, mouseY);
        }
    }

    private Box sectionButton(Section target) {
        return barButton(target.ordinal(), Section.values().length);
    }

    private static String sectionLabel(Section target, LandView land) {
        return switch (target) {
            case MAP -> Tr.s("screen.dynamicvillages.mayor.land.section_map", "Map");
            case PEOPLE -> Tr.s("screen.dynamicvillages.mayor.land.section_people", "People (%s)", land.people().size()
                    + (land.ownerId() != null ? 1 : 0));
            case RIGHTS -> Tr.s("screen.dynamicvillages.mayor.land.section_rights", "Rights");
            case PROTECT -> Tr.s("screen.dynamicvillages.mayor.land.section_protect", "Protection");
        };
    }

    /** Where each section's page starts under the buttons, from the window's top. */
    private int pageY() {
        return layout().below(layout().bar()).y();
    }

    /** The bottom of what the tab may draw on, from the window's top. */
    private int innerBottom() {
        return layout().content().bottom();
    }

    // ---------------------------------------------------------------------
    // Map page
    // ---------------------------------------------------------------------

    /** The page: all the sections have, down to the bottom margin. */
    private Box page() {
        return belowBox(barBox());
    }

    /** As high as the page, in the land's own proportions; the column beside it keeps its least width. */
    private Box mapBox(LandView land) {
        Box page = page();
        return VillageMap.fit(land, new Box(page.x(), page.y(), page.w() - SIDE_MIN_W - blockGap(), page.h()));
    }

    private void renderMapPage(GuiGraphics graphics, LandView land, int mouseX, int mouseY) {
        Box page = page();
        Box map = mapBox(land);
        screen.map().draw(graphics, land, map, List.of());
        int[] chunk = VillageMap.chunkAt(land, map, mouseX, mouseY);
        if (chunk != null) {
            LocalPlayer player = Minecraft.getInstance().player;
            screen.setDeferredTooltip(tooltipLines(mapTip(land, chunk[0], chunk[1],
                    VillageMap.on(land, map, land.townHall(), mouseX, mouseY),
                    player != null && VillageMap.on(land, map, player.blockPosition(), mouseX, mouseY),
                    !VillageMap.loaded(chunk[0], chunk[1]))));
        }
        int sideX = map.right() + blockGap();
        drawSide(graphics, land, new Box(sideX, page.y(), page.right() - sideX, page.h()), mouseX, mouseY);
    }

    private Component[] mapTip(LandView land, int chunkX, int chunkZ, boolean onHall, boolean onYou, boolean unloaded) {
        List<Component> lines = new ArrayList<>();
        if (onHall) lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.land.tip_town_hall", "Town Hall"))
                .withStyle(ChatFormatting.GOLD));
        if (onYou) lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.land.tip_you", "You are here"))
                .withStyle(ChatFormatting.WHITE));
        if (land.square().contains(chunkX, chunkZ)) {
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.land.tip_ours", "This village's land")));
            lines.add(ownerLine(land.ownerId() != null ? land.ownerName() : ""));
        } else if (land.border().contains(chunkX, chunkZ)) {
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.land.tip_ours_worked",
                    "This village's land: worked, not protected")));
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.land.tip_worked_buildings",
                    "Only its own buildings are locked here")).withStyle(ChatFormatting.GRAY));
            lines.add(ownerLine(land.ownerId() != null ? land.ownerName() : ""));
        } else {
            LandView.Neighbour neighbour = neighbourAt(land, chunkX, chunkZ);
            if (neighbour != null) {
                lines.add(Component.literal(neighbour.square().contains(chunkX, chunkZ)
                        ? Tr.s("screen.dynamicvillages.mayor.land.tip_other", "Another village's land")
                        : Tr.s("screen.dynamicvillages.mayor.land.tip_other_worked",
                                "Another village's land: worked, not protected")));
                if (!neighbour.villageName().isEmpty()) {
                    lines.add(Component.literal(neighbour.villageName()).withStyle(ChatFormatting.YELLOW));
                }
                lines.add(ownerLine(neighbour.ownerName()));
                if (neighbour.paused()) lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.land.tip_paused",
                        "Paused: its Town Hall token is out")).withStyle(ChatFormatting.GRAY));
            } else {
                lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.land.tip_wild", "Nobody's land")));
            }
        }
        if (unloaded) lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.land.tip_unloaded",
                "Too far from you to draw")).withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal(Tr.s("screen.dynamicvillages.mayor.land.tip_chunk", "Chunk %s, %s", chunkX, chunkZ))
                .withStyle(ChatFormatting.DARK_GRAY));
        return lines.toArray(Component[]::new);
    }

    private static Component ownerLine(String ownerName) {
        return Component.literal(ownerName.isEmpty()
                ? Tr.s("screen.dynamicvillages.mayor.land.tip_no_owner", "No owner")
                : Tr.s("screen.dynamicvillages.mayor.land.tip_owner", "Owner: %s", ownerName)).withStyle(ChatFormatting.GRAY);
    }

    @Nullable
    private static LandView.Neighbour neighbourAt(LandView land, int chunkX, int chunkZ) {
        for (LandView.Neighbour neighbour : land.neighbours()) {
            if (neighbour.border().contains(chunkX, chunkZ)) return neighbour;
        }
        return null;
    }

    /**
     * The column beside the map, ending level with the page: the owner, the land, where you are, the Cartographer's
     * map (when that job is in the game) and the key. The key and the button keep their height, the cards share the rest.
     */
    private void drawSide(GuiGraphics graphics, LandView land, Box side, int mouseX, int mouseY) {
        LocalPlayer player = Minecraft.getInstance().player;
        UUID me = me();
        boolean owned = land.ownerId() != null;
        int gap = blockGap();

        Box key = keyBox(land, side);
        drawKey(graphics, key, land.hasWorkedRing());
        Box cards = new Box(side.x(), side.y(), side.w(), key.y() - gap - side.y());
        if (CartographerSwitch.ON) {
            Box button = new Box(side.x(), key.y() - gap - MAP_BUTTON_H, side.w(), MAP_BUTTON_H);
            drawMapButton(graphics, land, button, mouseX, mouseY);
            cards = new Box(side.x(), side.y(), side.w(), button.y() - gap - side.y());
        }

        ClaimRank mine = me == null ? ClaimRank.VISITOR : land.rankOf(me);
        Component third = !land.claimsOn()
                ? Component.literal(Tr.s("screen.dynamicvillages.mayor.land.claims_off", "Claims are off")).withColor(DENIED)
                : owned && me != null ? Component.literal(youAre(mine)).withColor(rankColour(mine)) : null;
        Box card = MayorLayout.shareDown(cards, 0, 3, gap);
        drawCard(graphics, card, 28, rankWord(ClaimRank.OWNER), owned ? land.ownerName()
                : Tr.s("screen.dynamicvillages.mayor.land.nobody", "Nobody yet"), third, true);
        drawFace(graphics, land.ownerId(), card.x() + 6, card.y() + (card.h() - 16) / 2, 16);
        if (inside(mouseX, mouseY, card)) {
            if (!land.claimsOn()) {
                screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.land.claims_off_tip",
                        "Claims are off in this world, so\nnobody's land is kept safe.\nAn operator can turn them on\nwith /villager claim on."))));
            } else if (owned && me != null && land.isVisitor(me)) {
                screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.land.visiting_tip",
                        "Only the owner can change this village.\nYou can look at Info, Land and Log."))));
            }
        }

        card = MayorLayout.shareDown(cards, 1, 3, gap);
        drawCard(graphics, card, CARD_PAD, Tr.s("screen.dynamicvillages.mayor.land.card_land", "Land"),
                Tr.s("screen.dynamicvillages.mayor.land.card_size", "%s x %s chunks",
                        land.border().widthChunks(), land.border().depthChunks()),
                land.hasWorkedRing() ? Component.literal(Tr.s("screen.dynamicvillages.mayor.land.protected",
                        "Protected: %s x %s chunks", land.square().widthChunks(), land.square().depthChunks())).withColor(MUTED) : null,
                false);
        if (inside(mouseX, mouseY, card)) {
            screen.setDeferredTooltip(tooltipLines(linesOf(land.hasWorkedRing()
                    ? Tr.s("screen.dynamicvillages.mayor.land.protected_tip",
                            "The claim locks the land inside the gold edge.\nPast it, up to the outer edge, the villagers work\nthe land, but only their own buildings are locked.")
                    : Tr.s("screen.dynamicvillages.mayor.land.size_tip",
                            "Everything inside the gold edge,\nfrom the bottom of the world to the sky.\nVillages never overlap."))));
        }

        card = MayorLayout.shareDown(cards, 2, 3, gap);
        drawCard(graphics, card, CARD_PAD, Tr.s("screen.dynamicvillages.mayor.land.card_you", "Where you are"),
                whereYouAre(land, player), null, false);
    }

    /**
     * A card with its lines in the middle: what it is, then the fact, then a third line where it is high enough. A
     * card too low for two lines shows them in one. {@code lastFirst}: with room for two only, the third takes the label's place.
     */
    private void drawCard(GuiGraphics graphics, Box card, int inset, String label, String fact, @Nullable Component third,
                          boolean lastFirst) {
        graphics.fill(card.x(), card.y(), card.right(), card.bottom(), PANEL_BORDER);
        graphics.fill(card.x() + 1, card.y() + 1, card.right() - 1, card.bottom() - 1, ROW);
        int x = card.x() + inset;
        int w = card.right() - CARD_PAD - x;
        if (card.h() < 2 * CARD_LINE + 4) {
            int y = card.y() + (card.h() - 8) / 2;
            graphics.drawString(font, trim(label, w), x, y, MUTED, false);
            int factX = x + font.width(label) + 6;
            graphics.drawString(font, trim(fact, card.right() - CARD_PAD - factX), factX, y, TEXT, false);
            return;
        }
        boolean three = third != null && card.h() >= 3 * CARD_LINE + 5;
        boolean noLabel = third != null && !three && lastFirst;
        int lines = three ? 3 : 2;
        int y = card.y() + (card.h() - lines * CARD_LINE + 3) / 2;
        if (!noLabel) {
            graphics.drawString(font, trim(label, w), x, y, MUTED, false);
            y += CARD_LINE;
        }
        graphics.drawString(font, trim(fact, w), x, y, TEXT, false);
        if (three || noLabel) {
            int colour = third.getStyle().getColor() == null ? MUTED : 0xFF000000 | third.getStyle().getColor().getValue();
            graphics.drawString(font, trim(third.getString(), w), x, y + CARD_LINE, colour, false);
        }
    }

    /** "Open the village map", or how to get one. */
    private void drawMapButton(GuiGraphics graphics, LandView land, Box button, int mouseX, int mouseY) {
        mapButton = button;
        boolean over = inside(mouseX, mouseY, button);
        // From afar, with the Mayor's Book, no other window opens.
        boolean opens = land.mapped() && !menu.remote();
        drawSmallButton(graphics, button.x(), button.y(), button.w(), button.h(),
                Tr.s("screen.dynamicvillages.mayor.land.open_map", "Open the village map"), GOLD, opens, over && opens);
        if (!over) return;
        screen.setDeferredTooltip(tooltipLines(linesOf(land.mapped() && menu.remote()
                ? Tr.s("screen.dynamicvillages.mayor.land.map_by_book",
                        "Visit the Mayor to open the map,\nor right-click the token at the Map Room.")
                : land.mapped()
                ? Tr.s("screen.dynamicvillages.mayor.land.open_map_tip",
                        "The map your Cartographer draws:\nfields, trees, buildings and where everyone is.")
                : Tr.s("screen.dynamicvillages.mayor.land.no_map_tip",
                        "This village has no map yet.\nA Cartographer with a Map Room draws one.\nThe Mayor sells both tokens."))));
    }

    private String whereYouAre(LandView land, @Nullable LocalPlayer player) {
        if (player == null) return "";
        int chunkX = player.getBlockX() >> 4;
        int chunkZ = player.getBlockZ() >> 4;
        if (land.square().contains(chunkX, chunkZ)) {
            return Tr.s("screen.dynamicvillages.mayor.land.at_inside", "Inside the village's land");
        }
        if (land.border().contains(chunkX, chunkZ)) {
            return Tr.s("screen.dynamicvillages.mayor.land.at_worked", "On worked land, not protected");
        }
        return land.view().contains(chunkX, chunkZ)
                ? Tr.s("screen.dynamicvillages.mayor.land.at_outside", "Outside the village's land")
                : Tr.s("screen.dynamicvillages.mayor.land.at_far", "Off the map");
    }

    /** What a mark or an edge on the map means. */
    private record KeyLine(int colour, boolean mark, String word) {}

    private static List<KeyLine> keyLines(boolean worked) {
        List<KeyLine> out = new ArrayList<>(List.of(
                new KeyLine(VillageMap.HALL, true, Tr.s("screen.dynamicvillages.mayor.land.tip_town_hall", "Town Hall")),
                new KeyLine(VillageMap.YOU, true, Tr.s("screen.dynamicvillages.mayor.land.key_you", "You")),
                new KeyLine(GOLD, false, Tr.s("screen.dynamicvillages.mayor.land.key_village", "This village")),
                new KeyLine(VillageMap.NEIGHBOUR_EDGE, false, Tr.s("screen.dynamicvillages.mayor.land.key_other", "Another village"))));
        if (worked) out.add(new KeyLine(VillageMap.WORKED_EDGE, false,
                Tr.s("screen.dynamicvillages.mayor.land.key_worked", "Worked, not protected")));
        return out;
    }

    /** Two to a row where the words fit, at the column's bottom. */
    private int keyColumns(Box side) {
        int half = (side.w() - 2 * CARD_PAD) / 2;
        for (KeyLine line : keyLines(false)) if (14 + font.width(line.word()) + 4 > half) return 1;
        return 2;
    }

    private Box keyBox(LandView land, Box side) {
        int count = keyLines(land.hasWorkedRing()).size();
        int columns = keyColumns(side);
        int h = (count + columns - 1) / columns * CARD_LINE + 2 * CARD_PAD - 3;
        return new Box(side.x(), side.bottom() - h, side.w(), h);
    }

    private void drawKey(GuiGraphics graphics, Box box, boolean worked) {
        graphics.fill(box.x(), box.y(), box.right(), box.bottom(), PANEL_BORDER);
        graphics.fill(box.x() + 1, box.y() + 1, box.right() - 1, box.bottom() - 1, ROW);
        int columns = keyColumns(box);
        int columnW = (box.w() - 2 * CARD_PAD) / columns;
        List<KeyLine> lines = keyLines(worked);
        for (int i = 0; i < lines.size(); i++) {
            KeyLine line = lines.get(i);
            int x = box.x() + CARD_PAD + i % columns * columnW;
            int y = box.y() + CARD_PAD + i / columns * CARD_LINE;
            if (line.mark()) VillageMap.drawMarker(graphics, x + 4, y + 3, line.colour());
            else keySquare(graphics, x, y, line.colour());
            int room = i == lines.size() - 1 ? box.right() - CARD_PAD - x : columnW;
            graphics.drawString(font, trim(line.word(), room - 14), x + 14, y, MUTED, false);
        }
    }

    /** An empty square in the edge's colour, as the map draws a village's edge. */
    private static void keySquare(GuiGraphics graphics, int x, int y, int colour) {
        graphics.fill(x, y, x + 9, y + 8, colour);
        graphics.fill(x + 1, y + 1, x + 8, y + 7, 0xFF111111);
    }

    /** The player's face when their game knows them (online), else a plain head. */
    private static void drawFace(GuiGraphics graphics, @Nullable UUID playerId, int x, int y, int size) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = playerId == null || connection == null ? null : connection.getPlayerInfo(playerId);
        if (info != null) {
            PlayerFaceRenderer.draw(graphics, info.getSkin(), x, y, size);
        } else if (size >= 16) {
            graphics.renderFakeItem(new ItemStack(Items.PLAYER_HEAD), x, y);
        } else {
            graphics.fill(x, y, x + size, y + size, DIM);
        }
    }

    // ---------------------------------------------------------------------
    // People page
    // ---------------------------------------------------------------------

    /** The People list's bottom: over the owner's controls (and the line above them), or over the note line. */
    private int listBottom() {
        LandView land = menu.land();
        return (land != null && manages(land) ? controlsTop() : innerBottom() + 2) - LINE_H - 3;
    }

    /** From the window's top: the typed-name row; Hand over and Give up sit under it. */
    private int controlsTop() {
        return innerBottom() - CONTROL_H - GAP - CONTROL_H;
    }

    /** The list: the owner, the listed players by rank, then (for the owner) who else is online. */
    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        LandView land = menu.land();
        if (land == null) return out;
        if (land.ownerId() == null) {
            out.add(new Row(Kind.NOTE, null, Tr.s("screen.dynamicvillages.mayor.land.no_people", "Nobody owns it yet"),
                    ClaimRank.VISITOR));
            return out;
        }
        out.add(new Row(Kind.OWNER, land.ownerId(), land.ownerName(), ClaimRank.OWNER));
        List<LandView.Person> people = new ArrayList<>(land.people());
        people.sort(Comparator.comparingInt(person -> ClaimRank.LISTED.indexOf(person.rank())));
        for (LandView.Person person : people) out.add(new Row(Kind.MEMBER, person.id(), person.name(), person.rank()));
        if (!manages(land)) return out;
        out.add(new Row(Kind.HEADER, null, Tr.s("screen.dynamicvillages.mayor.land.online_now", "Online now"),
                ClaimRank.VISITOR));
        int before = out.size();
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            List<PlayerInfo> online = new ArrayList<>(connection.getOnlinePlayers());
            online.sort(Comparator.comparing(info -> info.getProfile().getName(), String.CASE_INSENSITIVE_ORDER));
            for (PlayerInfo info : online) {
                UUID id = info.getProfile().getId();
                if (land.rankOf(id) != ClaimRank.VISITOR) continue;
                out.add(new Row(Kind.ONLINE, id, info.getProfile().getName(), ClaimRank.VISITOR));
            }
        }
        if (out.size() == before) {
            out.add(new Row(Kind.NOTE, null, Tr.s("screen.dynamicvillages.mayor.land.nobody_online",
                    "Nobody else is online"), ClaimRank.VISITOR));
        }
        return out;
    }

    private void renderPeoplePage(GuiGraphics graphics, LandView land, int mouseX, int mouseY) {
        int x = innerX();
        boolean manages = manages(land);
        if (picked != null && land.rankOf(picked) == ClaimRank.VISITOR) picked = null;
        if (handOverUntil != 0 && ticks > handOverUntil) handOverUntil = 0;
        if (giveUpUntil != 0 && ticks > giveUpUntil) giveUpUntil = 0;

        peopleList.drawFrame(graphics);
        List<Row> rows = rows();
        for (int i = peopleList.first(); i < peopleList.end(); i++) {
            drawRow(graphics, rows.get(i), peopleList.card(i), manages, mouseX, mouseY);
        }
        peopleList.drawBar(graphics);

        // The line under the list: the last answer, else where the ranks' rights are set.
        drawAnswerLine(graphics, x, top() + listBottom() + 3,
                Tr.s("screen.dynamicvillages.mayor.land.rights_hint", "What each rank may do is set on the Rights page."));

        if (manages) drawControls(graphics, land, x, mouseX, mouseY);
    }

    private void drawAnswerLine(GuiGraphics graphics, int x, int y, String hint) {
        drawAnswerLine(graphics, x, y, hint, false);
    }

    /** Asking the Mayor, else this page's last answer, else the hint; {@code centred} under the page (Protection). */
    private void drawAnswerLine(GuiGraphics graphics, int x, int y, String hint, boolean centred) {
        String line = hint;
        int colour = DIM;
        if (waiting) {
            line = Tr.s("screen.dynamicvillages.mayor.land.waiting", "Asking the Mayor...");
            colour = MUTED;
        } else if (replyPage == section && menu.peopleReply() >= 0) {
            VillageClaims.PeopleReply reply = VillageClaims.PeopleReply.byIndex(menu.peopleReply());
            LandView land = menu.land();
            if (reply.realmConfirm() && (handOverUntil != 0 || giveUpUntil != 0) && land != null
                    && !land.realmTowns().isEmpty()) {
                // Every town that goes with this one, before the second click (the chat line names them all too).
                String towns = String.join(", ", land.realmTowns());
                line = reply == VillageClaims.PeopleReply.REALM_HAND_OVER_CONFIRM
                        ? Tr.s("screen.dynamicvillages.mayor.land.reply.realm_hand_over_confirm",
                        "Click again: %s gets every town, this one and %s.", menu.peopleReplyName(), towns)
                        : Tr.s("screen.dynamicvillages.mayor.land.reply.realm_give_up_confirm",
                        "Click again: every town is given up, this one and %s.", towns);
                colour = GOLD;
            } else if (!reply.realmConfirm()) {
                line = replyLine(reply, menu.peopleReplyName());
                colour = reply.success() ? ACCENT : DENIED;
            }
        }
        String text = trim(line, innerW());
        graphics.drawString(font, text, centred ? x + (innerW() - font.width(text)) / 2 : x, y, colour, false);
    }

    // ---------------------------------------------------------------------
    // Rights page (round 9)
    // ---------------------------------------------------------------------

    private int gridColW() {
        return Math.min(GRID_COL_MAX, (innerW() - GRID_LABEL_MIN) / GRID_RANKS.size());
    }

    private int gridLabelW() {
        return innerW() - gridColW() * GRID_RANKS.size();
    }

    /** One act's row: they share the page under the rank words, over the line at the bottom. */
    private Box gridRow(int row) {
        Box page = page();
        int y = page.y() + GRID_HEADER_H;
        return MayorLayout.shareDown(new Box(page.x(), y, page.w(), page.bottom() - LINE_H - GAP - y + 3),
                row, ClaimRights.ROWS.size(), 2);
    }

    private int gridCellW() {
        return Math.min(GRID_CELL_W, gridColW() - 6);
    }

    /** A cell's left edge: centred in its rank's column. */
    private int gridCellX(int x, int column) {
        return x + gridLabelW() + column * gridColW() + (gridColW() - gridCellW()) / 2;
    }

    private void renderRightsPage(GuiGraphics graphics, LandView land, int mouseX, int mouseY) {
        int x = innerX();
        int y = top() + pageY();
        int colW = gridColW();
        int labelW = gridLabelW();
        int cellW = gridCellW();
        boolean manages = manages(land);
        ClaimRights rights = land.rights();
        for (int column = 0; column < GRID_RANKS.size(); column++) {
            ClaimRank rank = GRID_RANKS.get(column);
            int cx = x + labelW + column * colW;
            String word = trim(rankWord(rank), colW - 2);
            graphics.drawString(font, word, cx + (colW - font.width(word)) / 2, y + 2, MUTED, false);
            if (inside(mouseX, mouseY, cx, y, colW, GRID_HEADER_H)) screen.setDeferredTooltip(tooltipLines(rankTip(rank)));
        }
        for (int row = 0; row < ClaimRights.ROWS.size(); row++) {
            ClaimLock.Act act = ClaimRights.ROWS.get(row);
            int ry = gridRow(row).y();
            int h = gridRow(row).h();
            // The switches sit inside the row's frame like a Settings row's button; flush on a small window.
            int inset = Math.max(0, Math.min(2, (h - 10) / 2));
            graphics.fill(x, ry, x + innerW(), ry + h, PANEL_BORDER);
            graphics.fill(x + 1, ry + 1, x + innerW() - 1, ry + h - 1, ROW);
            graphics.drawString(font, trim(actLabel(act), labelW - 10), x + 6, ry + (h - 8) / 2, TEXT, false);
            if (inside(mouseX, mouseY, x, ry, labelW, h)) {
                screen.setDeferredTooltip(tooltipLines(join(new Component[] {
                        Component.literal(actLabel(act)).withStyle(ChatFormatting.WHITE)}, linesOf(actTip(act)))));
            }
            for (int column = 0; column < GRID_RANKS.size(); column++) {
                ClaimRank rank = GRID_RANKS.get(column);
                int cx = gridCellX(x, column);
                boolean on = rights.allows(rank, act);
                boolean over = inside(mouseX, mouseY, cx, ry, cellW, h);
                drawCell(graphics, cx, ry + inset, cellW, h - inset * 2, on,
                        manages && ClaimRights.switchable(rank, act), over && !waiting);
                if (over) screen.setDeferredTooltip(tooltipLines(linesOf(cellTip(rank, act, on, manages))));
            }
        }
        String hint = sharedHint(land, manages,
                Tr.s("screen.dynamicvillages.mayor.land.rights_click", "Click Yes or No to change it. Owner and Hostile are fixed."));
        drawAnswerLine(graphics, x, page().bottom() - 8, hint);
    }

    /** The Rights and Protection pages' line: nobody owns it, claims are off, the owner's own hint, or who may change it. */
    private String sharedHint(LandView land, boolean manages, String ownerHint) {
        if (land.ownerId() == null) return Tr.s("screen.dynamicvillages.mayor.land.no_people", "Nobody owns it yet");
        if (!land.claimsOn()) {
            return Tr.s("screen.dynamicvillages.mayor.land.claims_off_page", "Claims are off in this world, so none of this is used.");
        }
        return manages ? ownerHint
                : Tr.s("screen.dynamicvillages.mayor.land.rights_owner_only", "Only %s can change these.", land.ownerName());
    }

    /**
     * One switch, Yes or No, in the Settings buttons' look. Greyed when it cannot be changed: the Owner and Hostile
     * columns always, every cell for anyone but the owner.
     */
    private void drawCell(GuiGraphics graphics, int x, int y, int w, int h, boolean on, boolean enabled,
                          boolean hovered) {
        String word = on ? Tr.s("screen.dynamicvillages.mayor.land.right_yes", "Yes")
                : Tr.s("screen.dynamicvillages.mayor.land.right_no", "No");
        drawToggleButton(graphics, x, y, w, h, trim(word, w - 4), on, enabled, hovered);
    }

    // ---------------------------------------------------------------------
    // Protection page (round 10)
    // ---------------------------------------------------------------------

    /** A guard's row: they share the page, over the line at the bottom. */
    private Box guardCard(LandGuard.Kind kind) {
        Box page = page();
        return MayorLayout.shareDown(new Box(page.x(), page.y(), page.w(), page.h() - 8 - GAP),
                kind.ordinal(), LandGuard.Kind.values().length, GAP);
    }

    private int guardButtonX(int x) {
        return x + innerW() - GUARD_BUTTON_W - GUARD_EDGE;
    }

    private int guardButtonY(LandGuard.Kind kind) {
        return guardCard(kind).y() + (guardCard(kind).h() - GUARD_BUTTON_H) / 2;
    }

    private void renderGuardsPage(GuiGraphics graphics, LandView land, int mouseX, int mouseY) {
        int x = innerX();
        boolean manages = manages(land);
        int bx = guardButtonX(x);
        int textW = bx - GUARD_EDGE - (x + GUARD_TEXT_X);
        for (LandGuard.Kind kind : LandGuard.Kind.values()) {
            int cy = guardCard(kind).y();
            int cardH = guardCard(kind).h();
            graphics.fill(x, cy, x + innerW(), cy + cardH, PANEL_BORDER);
            graphics.fill(x + 1, cy + 1, x + innerW() - 1, cy + cardH - 1, ROW);
            graphics.renderFakeItem(new ItemStack(guardIcon(kind)), x + GUARD_EDGE, cy + (cardH - 16) / 2);
            // Title and line as one block (18 high to the line's baseline), the same space above and below.
            int titleY = cy + (cardH - 18) / 2;
            graphics.drawString(font, trim(guardTitle(kind), textW), x + GUARD_TEXT_X, titleY, TEXT, false);
            graphics.drawString(font, trim(guardLine(kind), textW), x + GUARD_TEXT_X, titleY + 11, MUTED, false);
            boolean on = land.guards(kind);
            int by = guardButtonY(kind);
            boolean over = inside(mouseX, mouseY, bx, by, GUARD_BUTTON_W, GUARD_BUTTON_H);
            drawToggleButton(graphics, bx, by, GUARD_BUTTON_W, GUARD_BUTTON_H,
                    trim(on ? Tr.s("screen.dynamicvillages.mayor.land.guard_on", "On")
                            : Tr.s("screen.dynamicvillages.mayor.land.guard_off", "Off"), GUARD_BUTTON_W - 4),
                    on, manages, over && !waiting);
            if (over) {
                screen.setDeferredTooltip(tooltipLines(linesOf(!manages
                        ? Tr.s("screen.dynamicvillages.mayor.land.guard_owner_only", "Only %s can change this.", land.ownerName())
                        : on ? Tr.s("screen.dynamicvillages.mayor.land.guard_click_off", "On now.\nClick to turn it off.")
                        : Tr.s("screen.dynamicvillages.mayor.land.guard_click_on", "Off now.\nClick to turn it on."))));
            } else if (inside(mouseX, mouseY, x, cy, innerW(), cardH)) {
                // The row says it in one line; the hover says all of it.
                screen.setDeferredTooltip(tooltipLines(join(new Component[] {
                        Component.literal(guardTitle(kind)).withStyle(ChatFormatting.WHITE)}, linesOf(guardText(kind)))));
            }
        }
        drawAnswerLine(graphics, x, page().bottom() - 8, sharedHint(land, manages,
                Tr.s("screen.dynamicvillages.mayor.land.guard_hint", "Raids still do damage: ravagers break leaves and crops.")),
                true);
    }

    private void drawRow(GuiGraphics graphics, Row row, Box card, boolean manages, int mouseX, int mouseY) {
        int x = card.x();
        int y = card.y() + (card.h() - ROW_H) / 2;
        int w = card.w();
        boolean over = inside(mouseX, mouseY, card);
        switch (row.kind()) {
            case HEADER -> {
                graphics.drawString(font, trim(row.name(), w - 8), x + 4, y + 7, MUTED, false);
                graphics.fill(x + 4, y + ROW_H - 3, x + w - 4, y + ROW_H - 2, PANEL_BORDER);
                return;
            }
            case NOTE -> {
                graphics.drawString(font, trim(row.name(), w - 8), x + 4, y + 6, DIM, false);
                return;
            }
            default -> { }
        }
        boolean isPicked = row.kind() == Kind.MEMBER && row.id() != null && row.id().equals(picked);
        graphics.fill(x, card.y(), x + w, card.bottom(), isPicked ? ROW_SELECTED : over && manages && row.kind() == Kind.MEMBER
                ? ROW_HOVER : ROW);
        drawFace(graphics, row.id(), x + 3, y + 2, 16);
        int right = x + w - 4;
        int nameRoom;
        switch (row.kind()) {
            case OWNER -> {
                String word = rankWord(ClaimRank.OWNER);
                graphics.drawString(font, word, right - font.width(word), y + 6, GOLD, false);
                nameRoom = right - font.width(word) - 6 - (x + 24);
                if (over) screen.setDeferredTooltip(tooltipLines(rankTip(ClaimRank.OWNER)));
            }
            case MEMBER -> {
                if (manages) {
                    int removeX = right - REMOVE_BUTTON_W;
                    int rankX = removeX - 4 - RANK_BUTTON_W;
                    int by = y + (ROW_H - SMALL_BUTTON_H) / 2;
                    boolean onRank = over && inside(mouseX, mouseY, rankX, by, RANK_BUTTON_W, SMALL_BUTTON_H);
                    boolean onRemove = over && inside(mouseX, mouseY, removeX, by, REMOVE_BUTTON_W, SMALL_BUTTON_H);
                    drawSmallButton(graphics, rankX, by, RANK_BUTTON_W, rankWord(row.rank()), rankColour(row.rank()), true, onRank);
                    drawSmallButton(graphics, removeX, by, REMOVE_BUTTON_W,
                            Tr.s("screen.dynamicvillages.mayor.land.remove", "Remove"), MUTED, true, onRemove);
                    nameRoom = rankX - 6 - (x + 24);
                    if (onRank) {
                        screen.setDeferredTooltip(tooltipLines(join(rankTip(row.rank()), new Component[] {
                                Component.literal(Tr.s("screen.dynamicvillages.mayor.land.rank_click", "Click: make them %s.",
                                        rankWord(row.rank().nextListed()))).withStyle(ChatFormatting.GRAY)})));
                    } else if (onRemove) {
                        screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.land.remove_tip",
                                "Take %s off the list.\nThey are a Visitor here again.", row.name()))));
                    } else if (over && !isPicked) {
                        screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.land.pick_tip",
                                "Click to pick %s,\nthen Hand over below.", row.name()))));
                    }
                } else {
                    String word = rankWord(row.rank());
                    graphics.drawString(font, word, right - font.width(word), y + 6, rankColour(row.rank()), false);
                    nameRoom = right - font.width(word) - 6 - (x + 24);
                    if (over) screen.setDeferredTooltip(tooltipLines(rankTip(row.rank())));
                }
            }
            default -> {
                int addX = right - ADD_ROW_BUTTON_W;
                int by = y + (ROW_H - SMALL_BUTTON_H) / 2;
                boolean onAdd = over && inside(mouseX, mouseY, addX, by, ADD_ROW_BUTTON_W, SMALL_BUTTON_H);
                drawSmallButton(graphics, addX, by, ADD_ROW_BUTTON_W,
                        Tr.s("screen.dynamicvillages.mayor.land.add", "Add"), TEXT, !waiting, onAdd);
                nameRoom = addX - 6 - (x + 24);
                if (onAdd) {
                    screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.land.add_online_tip",
                            "Add %s as a Friend.\nChange the rank after.", row.name()))));
                }
            }
        }
        graphics.drawString(font, trim(row.name(), nameRoom), x + 24, y + 6, TEXT, false);
    }

    /** The owner's controls: a typed name and Add, then Hand over and Give up. */
    private void drawControls(GuiGraphics graphics, LandView land, int x, int mouseX, int mouseY) {
        int y = top() + controlsTop();
        int boxW = innerW() - ADD_NAME_W - 4;
        if (nameBox != null) {
            nameBox.setX(x);
            nameBox.setY(y);
            nameBox.setWidth(boxW);
        }
        boolean canAdd = !waiting && !typedName.isBlank();
        boolean onAdd = inside(mouseX, mouseY, x + boxW + 4, y, ADD_NAME_W, CONTROL_H);
        drawSmallButton(graphics, x + boxW + 4, y, ADD_NAME_W, CONTROL_H,
                Tr.s("screen.dynamicvillages.mayor.land.add", "Add"), TEXT, canAdd, onAdd);
        if (onAdd) {
            screen.setDeferredTooltip(tooltipLines(linesOf(Tr.s("screen.dynamicvillages.mayor.land.add_name_tip",
                    "Add the player named in the box as a Friend.\nThey do not need to be online."))));
        }

        int by = y + CONTROL_H + GAP;
        String pickedName = pickedName(land);
        boolean canHandOver = pickedName != null && land.rankOf(picked) != ClaimRank.HOSTILE && !waiting;
        String handLabel = handOverUntil != 0
                ? Tr.s("screen.dynamicvillages.mayor.land.sure", "Sure? Click again")
                : pickedName != null
                ? Tr.s("screen.dynamicvillages.mayor.land.hand_over_to", "Hand over to %s", pickedName)
                : Tr.s("screen.dynamicvillages.mayor.land.hand_over", "Hand over");
        boolean onHand = inside(mouseX, mouseY, x, by, sectionButtonW(), CONTROL_H);
        drawSmallButton(graphics, x, by, sectionButtonW(), CONTROL_H, handLabel,
                handOverUntil != 0 ? GOLD : TEXT, canHandOver, onHand);
        if (onHand) {
            // A realm moves as one (VillageClaims.handOver): name every town that goes with this one.
            screen.setDeferredTooltip(tooltipLines(linesOf(canHandOver
                    ? land.realmTowns().isEmpty()
                    ? Tr.s("screen.dynamicvillages.mayor.land.hand_over_tip", "%s becomes the owner.\nYou stay on as an Officer.",
                    pickedName)
                    : Tr.s("screen.dynamicvillages.mayor.land.hand_over_realm_tip",
                    "%s becomes the owner of every town\nin this realm, this one and: %s.\nYou stay on as an Officer in each.",
                    pickedName, String.join(", ", land.realmTowns()))
                    : Tr.s("screen.dynamicvillages.mayor.land.hand_over_off_tip",
                    "Click a person in the list first.\nThey must be an Officer or Friend."))));
        }
        int gx = secondSectionX(x);
        boolean onGive = inside(mouseX, mouseY, gx, by, sectionButtonW(), CONTROL_H);
        drawSmallButton(graphics, gx, by, sectionButtonW(), CONTROL_H, giveUpUntil != 0
                        ? Tr.s("screen.dynamicvillages.mayor.land.sure", "Sure? Click again")
                        : Tr.s("screen.dynamicvillages.mayor.land.give_up", "Give up the village"),
                giveUpUntil != 0 ? DENIED : TEXT, !waiting, onGive);
        if (onGive) {
            screen.setDeferredTooltip(tooltipLines(linesOf(land.realmTowns().isEmpty()
                    ? Tr.s("screen.dynamicvillages.mayor.land.give_up_tip",
                    "Nobody will own this village\nand the list is emptied.")
                    : Tr.s("screen.dynamicvillages.mayor.land.give_up_realm_tip",
                    "Nobody will own any town of this realm:\nthis one and %s.\nEvery town's list is emptied.",
                    String.join(", ", land.realmTowns())))));
        }
    }

    @Nullable
    private String pickedName(LandView land) {
        if (picked == null) return null;
        for (LandView.Person person : land.people()) {
            if (person.id().equals(picked)) return person.name();
        }
        return null;
    }

    private void drawSmallButton(GuiGraphics graphics, int x, int y, int w, String label, int colour,
                                 boolean enabled, boolean hovered) {
        drawSmallButton(graphics, x, y, w, SMALL_BUTTON_H, label, colour, enabled, hovered);
    }

    private void drawSmallButton(GuiGraphics graphics, int x, int y, int w, int h, String label, int colour,
                                 boolean enabled, boolean hovered) {
        graphics.fill(x, y, x + w, y + h, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, !enabled ? 0xFF1A1A1A : hovered ? ROW_HOVER : 0xFF222222);
        String text = trim(label, w - 6);
        graphics.drawString(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, enabled ? colour : DIM, false);
    }

    // ---------------------------------------------------------------------
    // Words
    // ---------------------------------------------------------------------

    static String rankWord(ClaimRank rank) {
        return switch (rank) {
            case OWNER -> Tr.s("screen.dynamicvillages.mayor.land.rank.owner", "Owner");
            case OFFICER -> Tr.s("screen.dynamicvillages.mayor.land.rank.officer", "Officer");
            case FRIEND -> Tr.s("screen.dynamicvillages.mayor.land.rank.friend", "Friend");
            case VISITOR -> Tr.s("screen.dynamicvillages.mayor.land.rank.visitor", "Visitor");
            case HOSTILE -> Tr.s("screen.dynamicvillages.mayor.land.rank.hostile", "Hostile");
        };
    }

    private static int rankColour(ClaimRank rank) {
        return switch (rank) {
            case OWNER -> GOLD;
            case OFFICER -> ACCENT;
            case FRIEND -> TEXT;
            case VISITOR -> MUTED;
            case HOSTILE -> DENIED;
        };
    }

    /** Who a rank is; what it may do is the Rights page (round 9). */
    private static Component[] rankTip(ClaimRank rank) {
        String text = switch (rank) {
            case OWNER -> Tr.s("screen.dynamicvillages.mayor.land.rank.owner_tip",
                    "Can do everything here. The only one\nwho changes the list and the rights.");
            case OFFICER -> Tr.s("screen.dynamicvillages.mayor.land.rank.officer_tip",
                    "Your trusted helpers.\nWhat they may do is on the Rights page.");
            case FRIEND -> Tr.s("screen.dynamicvillages.mayor.land.rank.friend_tip",
                    "Players you trust.\nWhat they may do is on the Rights page.");
            case VISITOR -> Tr.s("screen.dynamicvillages.mayor.land.rank.visitor_tip",
                    "Anyone not on the list.\nWhat they may do is on the Rights page.");
            case HOSTILE -> Tr.s("screen.dynamicvillages.mayor.land.rank.hostile_tip",
                    "Can do nothing here.\nVillagers hide from them\nand guards fight them.");
        };
        return join(new Component[] {Component.literal(rankWord(rank)).withStyle(ChatFormatting.WHITE)}, linesOf(text));
    }

    private static String youAre(ClaimRank rank) {
        return switch (rank) {
            case OWNER -> Tr.s("screen.dynamicvillages.mayor.land.you_own", "That is you");
            case OFFICER -> Tr.s("screen.dynamicvillages.mayor.land.you_officer", "You are an Officer");
            case FRIEND -> Tr.s("screen.dynamicvillages.mayor.land.you_friend", "You are a Friend");
            case VISITOR -> Tr.s("screen.dynamicvillages.mayor.land.visiting", "You are visiting");
            case HOSTILE -> Tr.s("screen.dynamicvillages.mayor.land.you_hostile", "You are Hostile here");
        };
    }

    private static String replyLine(VillageClaims.PeopleReply reply, String name) {
        return switch (reply) {
            case ADDED -> Tr.s("screen.dynamicvillages.mayor.land.reply.added", "%s is on the list now.", name);
            case RANK_SET -> Tr.s("screen.dynamicvillages.mayor.land.reply.rank_set", "Rank changed for %s.", name);
            case REMOVED -> Tr.s("screen.dynamicvillages.mayor.land.reply.removed", "%s is off the list.", name);
            case HANDED_OVER -> Tr.s("screen.dynamicvillages.mayor.land.reply.handed_over", "%s owns this village now.", name);
            case GAVE_UP -> Tr.s("screen.dynamicvillages.mayor.land.reply.gave_up", "Nobody owns this village now.");
            case ALREADY_LISTED -> Tr.s("screen.dynamicvillages.mayor.land.reply.already", "%s is already on the list.", name);
            case NOT_FOUND -> Tr.s("screen.dynamicvillages.mayor.land.reply.not_found", "Could not find a player called %s.", name);
            case IS_OWNER -> Tr.s("screen.dynamicvillages.mayor.land.reply.is_owner", "%s owns this village.", name);
            case FULL -> Tr.s("screen.dynamicvillages.mayor.land.reply.full", "The list is full.");
            case NOT_OWNER -> Tr.s("screen.dynamicvillages.mayor.land.reply.not_owner", "Only the owner can change this.");
            case NOT_LISTED -> Tr.s("screen.dynamicvillages.mayor.land.reply.not_listed", "%s is not on the list.", name);
            case HOSTILE_HEIR -> Tr.s("screen.dynamicvillages.mayor.land.reply.hostile_heir",
                    "Make %s an Officer or Friend first.", name);
            case RIGHT_SET, GUARD_SET -> Tr.s("screen.dynamicvillages.mayor.land.reply.right_set", "Saved. It works at once.");
            case RIGHT_FIXED -> Tr.s("screen.dynamicvillages.mayor.land.reply.right_fixed",
                    "The Owner and Hostile columns cannot be changed.");
            // Worded with the realm's towns in drawAnswerLine.
            case REALM_HAND_OVER_CONFIRM, REALM_GIVE_UP_CONFIRM -> "";
        };
    }

    /** A Protection card's title. */
    private static String guardTitle(LandGuard.Kind kind) {
        return switch (kind) {
            case EXPLOSIONS -> Tr.s("screen.dynamicvillages.mayor.land.guard.explosions", "Explosions break nothing");
            case FIRE -> Tr.s("screen.dynamicvillages.mayor.land.guard.fire", "Fire does not spread");
            case ENDERMEN -> Tr.s("screen.dynamicvillages.mayor.land.guard.endermen", "Endermen take nothing");
        };
    }

    /** A Protection row's one line under its title. */
    private static String guardLine(LandGuard.Kind kind) {
        return switch (kind) {
            case EXPLOSIONS -> Tr.s("screen.dynamicvillages.mayor.land.guard.explosions_line", "Creepers and TNT break no blocks here");
            case FIRE -> Tr.s("screen.dynamicvillages.mayor.land.guard.fire_line", "Fire here burns nothing and goes out");
            case ENDERMEN -> Tr.s("screen.dynamicvillages.mayor.land.guard.endermen_line", "Endermen leave the blocks here alone");
        };
    }

    private static Item guardIcon(LandGuard.Kind kind) {
        return switch (kind) {
            case EXPLOSIONS -> Items.TNT;
            case FIRE -> Items.FLINT_AND_STEEL;
            case ENDERMEN -> Items.ENDER_PEARL;
        };
    }

    /** A Protection row's hover: what it covers in full. */
    private static String guardText(LandGuard.Kind kind) {
        return switch (kind) {
            case EXPLOSIONS -> Tr.s("screen.dynamicvillages.mayor.land.guard.explosions_text",
                    "Creepers, TNT and fireballs break no blocks\nhere, nor item frames, armour stands or carts.");
            case FIRE -> Tr.s("screen.dynamicvillages.mayor.land.guard.fire_text",
                    "Fire burns nothing here and soon goes out.\nFireplaces on netherrack keep burning.");
            case ENDERMEN -> Tr.s("screen.dynamicvillages.mayor.land.guard.endermen_text",
                    "Endermen do not pick up or put down\nblocks on this land.");
        };
    }

    /** A Rights row's name. */
    private static String actLabel(ClaimLock.Act act) {
        return switch (act) {
            case BUILD -> Tr.s("screen.dynamicvillages.mayor.land.right.build", "Build and break");
            case USE -> Tr.s("screen.dynamicvillages.mayor.land.right.use", "Chests and blocks");
            case DOOR -> Tr.s("screen.dynamicvillages.mayor.land.right.door", "Doors and gates");
            case PEN_ANIMAL -> Tr.s("screen.dynamicvillages.mayor.land.right.pen_animal", "Pen animals");
            case SHOP -> Tr.s("screen.dynamicvillages.mayor.land.right.shop", "Mayor's Shop");
            case LOOK -> Tr.s("screen.dynamicvillages.mayor.land.right.look", "Look at windows");
            case MANAGE -> Tr.s("screen.dynamicvillages.mayor.land.right.manage", "Run the village");
            case RAID_OMEN -> Tr.s("screen.dynamicvillages.mayor.land.right.raid_omen", "Bring Bad Omen raids");
            case HARM_RESIDENT -> Tr.s("screen.dynamicvillages.mayor.land.right.harm_resident", "Hurt villagers");
            case WAYSTONE -> Tr.s("screen.dynamicvillages.mayor.land.right.waystone", "Use waystones");
        };
    }

    /** What a Rights row covers, for its hover. */
    private static String actTip(ClaimLock.Act act) {
        return switch (act) {
            case BUILD -> Tr.s("screen.dynamicvillages.mayor.land.right.build_tip",
                    "Break and place blocks, use buckets\nand tools on blocks, trample crops.");
            case USE -> Tr.s("screen.dynamicvillages.mayor.land.right.use_tip",
                    "Chests, buttons, beds, bells, item frames,\narmour stands, chest carts, building tokens,\njob tokens and name tags on villagers.");
            case DOOR -> Tr.s("screen.dynamicvillages.mayor.land.right.door_tip",
                    "Open doors, trapdoors and fence gates.");
            case PEN_ANIMAL -> Tr.s("screen.dynamicvillages.mayor.land.right.pen_animal_tip",
                    "Hurt, lead, shear, milk, feed or ride\nthe animals in this village's pens.");
            case SHOP -> Tr.s("screen.dynamicvillages.mayor.land.right.shop_tip",
                    "Buy from the Mayor's Shop tab,\nand buy a new Town Hall token.");
            case LOOK -> Tr.s("screen.dynamicvillages.mayor.land.right.look_tip",
                    "Click a building token to look at its window.\nFor players who may not use chests and blocks;\nthe others open the windows anyway.");
            case MANAGE -> Tr.s("screen.dynamicvillages.mayor.land.right.manage_tip",
                    "The Mayor's Settings, village rules and raids,\nhow each villager works, room settings\nand who sleeps where.");
            case RAID_OMEN -> Tr.s("screen.dynamicvillages.mayor.land.right.raid_omen_tip",
                    "Start a Bad Omen raid on this village\n(or make one stronger) with a Bad Omen,\neven while nobody is home.");
            case HARM_RESIDENT -> Tr.s("screen.dynamicvillages.mayor.land.right.harm_resident_tip",
                    "Hurt this village's villagers,\nits Mayor and its golems.");
            case WAYSTONE -> Tr.s("screen.dynamicvillages.mayor.land.right.waystone_tip",
                    "Open the waystones on this village's land\nand teleport to them, even without\nChests and blocks. Officers always can.");
        };
    }

    /** A Rights cell's hover: whether that rank may, and for the owner how to change it. */
    private static String cellTip(ClaimRank rank, ClaimLock.Act act, boolean on, boolean manages) {
        if (rank == ClaimRank.OWNER) {
            return Tr.s("screen.dynamicvillages.mayor.land.right.owner_cell", "The owner may always do this.");
        }
        if (rank == ClaimRank.HOSTILE) {
            return Tr.s("screen.dynamicvillages.mayor.land.right.hostile_cell", "Hostile players may never do this.");
        }
        if (!ClaimRights.switchable(rank, act)) {
            return Tr.s("screen.dynamicvillages.mayor.land.right.fixed_cell", "%s may always do this.", rankPlural(rank));
        }
        String said = on
                ? Tr.s("screen.dynamicvillages.mayor.land.right.allowed", "%s may do this:\n%s.", rankPlural(rank), actLabel(act))
                : Tr.s("screen.dynamicvillages.mayor.land.right.refused", "%s may not do this:\n%s.", rankPlural(rank), actLabel(act));
        if (!manages) return said;
        return said + "\n" + (on ? Tr.s("screen.dynamicvillages.mayor.land.right.click_off", "Click to say No.")
                : Tr.s("screen.dynamicvillages.mayor.land.right.click_on", "Click to say Yes."));
    }

    private static String rankPlural(ClaimRank rank) {
        return switch (rank) {
            case OFFICER -> Tr.s("screen.dynamicvillages.mayor.land.rank.officers", "Officers");
            case FRIEND -> Tr.s("screen.dynamicvillages.mayor.land.rank.friends", "Friends");
            case VISITOR -> Tr.s("screen.dynamicvillages.mayor.land.rank.visitors", "Visitors");
            default -> rankWord(rank);
        };
    }

    // ---------------------------------------------------------------------
    // Clicks and keys
    // ---------------------------------------------------------------------

    boolean mouseClicked(double mouseX, double mouseY) {
        LandView land = menu.land();
        if (land == null) return false;
        int x = innerX();
        for (Section each : Section.values()) {
            if (!inside(mouseX, mouseY, sectionButton(each))) continue;
            section = each;
            if (each == Section.MAP) screen.map().refresh();
            return true;
        }
        if (section == Section.RIGHTS) return clickRights(land, x, mouseX, mouseY);
        if (section == Section.PROTECT) return clickGuards(land, x, mouseX, mouseY);
        if (section == Section.MAP && land.mapped() && !menu.remote()
                && inside(mouseX, mouseY, mapButton)) {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.alex.test.network.MayorBuildingPayloads.OpenMap(menu.mayorId(), java.util.Optional.empty()));
            return true;
        }
        if (section != Section.PEOPLE) return false;
        boolean manages = manages(land);
        if (inside(mouseX, mouseY, peopleList.frame())) {
            if (!manages || waiting) return true;
            int index = peopleList.at(mouseX, mouseY);
            if (index < 0) return true;
            Row row = rows().get(index);
            Box card = peopleList.card(index);
            int rowY = card.y() + (card.h() - ROW_H) / 2;
            int right = card.right() - 4;
            int by = rowY + (ROW_H - SMALL_BUTTON_H) / 2;
            if (row.kind() == Kind.MEMBER) {
                int removeX = right - REMOVE_BUTTON_W;
                int rankX = removeX - 4 - RANK_BUTTON_W;
                if (inside(mouseX, mouseY, rankX, by, RANK_BUTTON_W, SMALL_BUTTON_H)) {
                    send(VillageClaims.PeopleAction.SET_RANK, row.id(), "", row.rank().nextListed());
                } else if (inside(mouseX, mouseY, removeX, by, REMOVE_BUTTON_W, SMALL_BUTTON_H)) {
                    if (row.id().equals(picked)) picked = null;
                    send(VillageClaims.PeopleAction.REMOVE, row.id(), "", ClaimRank.VISITOR);
                } else {
                    picked = row.id().equals(picked) ? null : row.id();
                    handOverUntil = 0;
                }
            } else if (row.kind() == Kind.ONLINE
                    && inside(mouseX, mouseY, right - ADD_ROW_BUTTON_W, by, ADD_ROW_BUTTON_W, SMALL_BUTTON_H)) {
                send(VillageClaims.PeopleAction.ADD_ONLINE, row.id(), "", ClaimRank.FRIEND);
            }
            return true;
        }
        if (!manages) return false;
        int cy = top() + controlsTop();
        int boxW = innerW() - ADD_NAME_W - 4;
        if (inside(mouseX, mouseY, x + boxW + 4, cy, ADD_NAME_W, CONTROL_H)) {
            submitName();
            return true;
        }
        int by = cy + CONTROL_H + GAP;
        if (inside(mouseX, mouseY, x, by, sectionButtonW(), CONTROL_H)) {
            if (waiting || pickedName(land) == null || land.rankOf(picked) == ClaimRank.HOSTILE) return true;
            if (handOverUntil != 0) {
                handOverUntil = 0;
                send(VillageClaims.PeopleAction.HAND_OVER, picked, VillageClaims.SCREEN_CONFIRMED, ClaimRank.VISITOR);
            } else if (!land.realmTowns().isEmpty()) {
                // Realms: the server answers the first click with every town that goes too, then waits for the second.
                send(VillageClaims.PeopleAction.HAND_OVER, picked, "", ClaimRank.VISITOR);
            } else {
                handOverUntil = ticks + CONFIRM_TICKS;
            }
            return true;
        }
        if (inside(mouseX, mouseY, secondSectionX(x), by, sectionButtonW(), CONTROL_H)) {
            if (waiting) return true;
            if (giveUpUntil != 0) {
                giveUpUntil = 0;
                send(VillageClaims.PeopleAction.GIVE_UP, null, VillageClaims.SCREEN_CONFIRMED, ClaimRank.VISITOR);
            } else if (!land.realmTowns().isEmpty()) {
                send(VillageClaims.PeopleAction.GIVE_UP, null, "", ClaimRank.VISITOR);
            } else {
                giveUpUntil = ticks + CONFIRM_TICKS;
            }
            return true;
        }
        return false;
    }

    /** Enter in the name box, or its Add button: list the typed player as a Friend. */
    void submitName() {
        String name = typedName.trim();
        if (waiting || name.isEmpty()) return;
        send(VillageClaims.PeopleAction.ADD_NAME, null, name, ClaimRank.FRIEND);
        typedName = "";
        if (nameBox != null) nameBox.setValue("");
    }

    private void send(VillageClaims.PeopleAction action, @Nullable UUID target, String name, ClaimRank rank) {
        waiting = true;
        waitingSince = ticks;
        replyPage = Section.PEOPLE;
        PacketDistributor.sendToServer(new MayorTradePayloads.ClaimPeople(screen.mayorId(), action.ordinal(),
                Optional.ofNullable(target), name, rank.ordinal()));
    }

    /** A click on a Protection switch: the owner turns that guard on or off. */
    private boolean clickGuards(LandView land, int x, double mouseX, double mouseY) {
        for (LandGuard.Kind kind : LandGuard.Kind.values()) {
            if (!inside(mouseX, mouseY, guardButtonX(x), guardButtonY(kind), GUARD_BUTTON_W, GUARD_BUTTON_H)) continue;
            if (manages(land) && !waiting) {
                waiting = true;
                waitingSince = ticks;
                replyPage = Section.PROTECT;
                PacketDistributor.sendToServer(new MayorTradePayloads.ClaimGuard(screen.mayorId(), kind.ordinal(),
                        !land.guards(kind)));
            }
            return true;
        }
        return false;
    }

    /** A click on the Rights grid: the owner flips an Officer, Friend or Visitor cell. */
    private boolean clickRights(LandView land, int x, double mouseX, double mouseY) {
        if (!inside(mouseX, mouseY, page())) return false;
        if (!manages(land) || waiting) return true;
        int row = 0;
        while (row < ClaimRights.ROWS.size() && !inside(mouseX, mouseY, gridRow(row))) row++;
        if (row >= ClaimRights.ROWS.size()) return true;
        ClaimLock.Act act = ClaimRights.ROWS.get(row);
        for (int column = 0; column < GRID_RANKS.size(); column++) {
            ClaimRank rank = GRID_RANKS.get(column);
            if (!ClaimRights.switchable(rank, act)
                    || !inside(mouseX, mouseY, gridCellX(x, column), gridRow(row).y(), gridCellW(), gridRow(row).h())) continue;
            waiting = true;
            waitingSince = ticks;
            replyPage = Section.RIGHTS;
            PacketDistributor.sendToServer(new MayorTradePayloads.ClaimRight(screen.mayorId(), act.ordinal(),
                    rank.ordinal(), !land.rights().allows(rank, act)));
            return true;
        }
        return true;
    }
}
