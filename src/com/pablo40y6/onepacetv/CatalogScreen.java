package com.pablo40y6.onepacetv;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.pablo40y6.onepacetv.PlaybackCatalog.Arc;
import com.pablo40y6.onepacetv.PlaybackCatalog.Episode;
import com.pablo40y6.onepacetv.SubtitleSources.Source;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntConsumer;

final class CatalogScreen extends LinearLayout {
    interface OnPlay { void open(Episode episode); }

    private static final int BACKGROUND = 0xff0b1525;
    private static final int PANEL = 0xff1b2738;
    private static final int BORDER = 0xff394658;
    private static final int FOCUSED = 0xffffe4a6;
    private static final int GOLD = 0xffffbb48;
    private static final int TEXT = 0xfff8ebd2;
    private static final int MUTED = 0xffd0c8bd;
    private static final int HOME_ARC_LIMIT = 3;
    private static final String PROGRESS_HINT = "→  Opciones de progreso";
    private static final String POSITION_PREFIX = "position:";
    private static final String SPANISH_PREFERENCE = "spanish-subtitles";
    private static final String LAST_VIEWED = "last-viewed-at";
    private static final String LAST_RECAP_OFFER = "last-recap-offer";
    private static final String[][] HELP_PAGES = {
            {"Encuentra tu capítulo",
                    "Continuar recupera el capítulo y el minuto donde lo dejaste.",
                    "En Capítulos eliges uno del arco actual. Todos los arcos abre el catálogo completo.",
                    "En Subtítulos eliges español o inglés. La ficha indica si el capítulo solo está en inglés."},
            {"Controla el vídeo con el mando",
                    "OK pausa o reanuda. Pulsa Abajo para ver los saltos de 10 segundos y 1 minuto, cambiar de capítulo o saltar la intro cuando esté disponible.",
                    "Pulsa Abajo otra vez para ir a la barra. Usa Izquierda o Derecha para saltar 10 segundos y mantén pulsado para avanzar más rápido.",
                    "Durante la cuenta atrás del siguiente capítulo, pulsa Abajo y confirma Cancelar."},
            {"Gestiona lo que ya has visto",
                    "Pulsa Derecha sobre un capítulo para cambiar su marca de visto.",
                    "Si ya ibas por ese capítulo, marca los anteriores del arco o de toda la serie. Continuar quedará en el capítulo elegido.",
                    "En Todos los arcos, pulsa Derecha sobre un arco para reiniciar su progreso."},
            {"Recuerda la historia",
                    "Anteriormente… repasa hasta cinco capítulos consecutivos marcados como vistos antes del que vas a abrir.",
                    "Tras una pausa larga, Continuar puede ofrecerte el resumen. Puedes ir al capítulo en cualquier momento.",
                    "Cuando haya una actualización, la app te avisará al abrirla y podrás instalarla con el mando."}
    };

    private PlaybackCatalog catalog;
    private final OnPlay onPlay;
    private final Runnable changeLanguage;
    private final SharedPreferences preferences;
    private final SubtitleSources subtitles;
    private final Recaps recaps;
    private final Set<String> watched;
    private Episode current;
    private Arc browsing;
    private boolean showingArcs;
    private boolean returnToArcs;
    private boolean recapOpen;
    private boolean helpOpen;
    private int homeFocus;

    CatalogScreen(Context context, PlaybackCatalog catalog, SubtitleSources subtitles, Recaps recaps, OnPlay onPlay,
                  Runnable changeLanguage) {
        super(context);
        this.catalog = catalog;
        this.subtitles = subtitles;
        this.recaps = recaps;
        this.onPlay = onPlay;
        this.changeLanguage = changeLanguage;
        preferences = context.getSharedPreferences("one-pace-tv-progress", Context.MODE_PRIVATE);
        current = catalog.resume(preferences.getString("current", null));
        watched = new HashSet<>(preferences.getStringSet("watched", Collections.emptySet()));
        setOrientation(VERTICAL);
        setBackgroundColor(BACKGROUND);
    }

    void started(Episode episode) {
        current = episode;
        preferences.edit().putString("current", episode.id).apply();
    }

    boolean isHome() {
        return !isReading() && browsing == null && !showingArcs;
    }

    boolean isReading() {
        return recapOpen || helpOpen;
    }

    void updateCatalog(PlaybackCatalog replacement) {
        catalog = replacement;
        current = catalog.resume(current.id);
        showHome(homeFocus);
    }

    void completed(Episode episode, boolean spanish) {
        watched.add(episode.id);
        Episode next = catalog.next(episode);
        current = next == null ? episode : next;
        preferences.edit().putString("current", current.id).putStringSet("watched", new HashSet<>(watched))
                .putLong(LAST_VIEWED, System.currentTimeMillis()).remove(positionKey(episode, spanish)).apply();
    }

    EpisodeProgress position(Episode episode) {
        return position(episode, playbackSource(episode).spanish());
    }

    EpisodeProgress position(Episode episode, boolean spanish) {
        return EpisodeProgress.fromStorage(preferences.getString(positionKey(episode, spanish), null));
    }

    void savePosition(Episode episode, EpisodeProgress progress, boolean spanish, long viewedAt) {
        String key = positionKey(episode, spanish);
        if (progress.positionMs == 0) preferences.edit().remove(key).apply();
        else {
            SharedPreferences.Editor editor = preferences.edit().putString(key, progress.storedValue());
            long lastViewed = preferences.getLong(LAST_VIEWED, 0);
            if (viewedAt > lastViewed) editor.putLong(LAST_VIEWED, viewedAt);
            editor.apply();
        }
    }

    private static String positionKey(Episode episode, boolean spanish) {
        return POSITION_PREFIX + (spanish ? "es-419:" : "") + episode.id;
    }

    boolean prefersSpanish() {
        return preferences.getBoolean(SPANISH_PREFERENCE, false);
    }

    boolean hasLanguagePreference() {
        return preferences.contains(SPANISH_PREFERENCE);
    }

    void selectLanguage(boolean spanish) {
        preferences.edit().putBoolean(SPANISH_PREFERENCE, spanish).apply();
    }

    Source playbackSource(Episode episode) {
        Source spanish = prefersSpanish() ? subtitles.spanish(episode.id) : null;
        return spanish == null ? episode.englishSource() : spanish;
    }

    void showHome() {
        showHome(0);
    }

    private void showHome(int rememberedFocus) {
        recapOpen = false;
        helpOpen = false;
        browsing = null;
        showingArcs = false;
        removeAllViews();
        setPadding(0, 0, 0, 0);

        FrameLayout screen = new FrameLayout(getContext());
        addView(screen, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addBackdrop(screen, current.arc);

        LinearLayout content = column();
        content.setPadding(dp(32), dp(20), dp(32), dp(24));
        screen.addView(content, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        boolean compact = getResources().getConfiguration().screenHeightDp < 430;
        LinearLayout hero = column();
        int heroWeight = compact ? 65 : 58;
        content.addView(hero, new LayoutParams(LayoutParams.MATCH_PARENT, 0, heroWeight));
        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(text("One Pace TV", 22, TEXT, true), new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        Button help = button("Cómo funciona", false, () -> showHelp(0));
        help.setTextSize(15);
        header.addView(help, new LayoutParams(dp(148), dp(36)));
        hero.addView(header);
        LinearLayout story = column();
        story.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(story, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        TextView heading = text(current.arc.title, compact ? 34 : 48, TEXT, true);
        heading.setMaxWidth(dp(600));
        heading.setMaxLines(compact ? 1 : 2);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        story.addView(heading);
        EpisodeProgress position = position(current);
        String language = playbackSource(current).spanish() ? "Subtítulos en español"
                : prefersSpanish() ? "Solo disponible en inglés" : "Subtítulos en inglés";
        String detail = chapterLabel(current) + " · " + language;
        if (position != null) detail += " · " + position.timeLabel();
        addWithTopMargin(story, text(detail, compact ? 16 : 19, MUTED, false), 4);

        LinearLayout actions = new LinearLayout(getContext());
        addWithTopMargin(story, actions, compact ? 8 : 12);
        LinearLayout playbackActions = column();
        LinearLayout catalogueActions = column();
        actions.addView(playbackActions, new LayoutParams(dp(182), LayoutParams.WRAP_CONTENT));
        LayoutParams catalogueParams = new LayoutParams(dp(182), LayoutParams.WRAP_CONTENT);
        catalogueParams.leftMargin = dp(12);
        actions.addView(catalogueActions, catalogueParams);
        int controlHeight = compact ? 34 : 43;
        String action = position != null ? "Continuar" : watched.contains(current.id) ? "Volver a ver"
                : preferences.contains("current") ? "Continuar" : "Ver capítulo";
        Button play = button("\u25b6  " + action, true, this::playFromHome);
        play.setContentDescription(action);
        Button chapters = button("Capítulos", false, () -> showChapters(current.arc, false));
        addHomeAction(playbackActions, play, controlHeight, false);
        addHomeAction(catalogueActions, chapters, controlHeight, false);
        Button subtitlesButton = button(prefersSpanish() ? "Subtítulos · Español" : "Subtítulos · Inglés", false,
                changeLanguage);
        addHomeAction(catalogueActions, subtitlesButton, controlHeight, true);

        List<Recaps.Entry> availableRecap = recaps.before(catalog, current, watched, Recaps.MAX_CHAPTERS);
        Button recap = null;
        if (!availableRecap.isEmpty()) {
            recap = button("Anteriormente…", false, () -> showRecap(current, availableRecap, 0));
            recap.setContentDescription("Anteriormente en One Piece");
            addHomeAction(playbackActions, recap, controlHeight, true);
        }

        LinearLayout covers = column();
        content.addView(covers, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 100 - heroWeight));
        LinearLayout sectionHeader = new LinearLayout(getContext());
        sectionHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView sectionTitle = text("Arcos", 25, TEXT, true);
        sectionHeader.addView(sectionTitle, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        Button all = button("Todos los arcos", false, () -> showArcs(current.arc));
        all.setTextSize(15);
        sectionHeader.addView(all, new LayoutParams(dp(148), dp(36)));
        covers.addView(sectionHeader, new LayoutParams(LayoutParams.MATCH_PARENT, dp(compact ? 38 : 44)));

        LinearLayout cards = new LinearLayout(getContext());
        cards.setWeightSum(HOME_ARC_LIMIT);
        covers.addView(cards, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        List<Arc> homeArcs = recentArcs(catalog.arcs(), current.arc);
        View[] focus = new View[homeArcs.size() + 6];
        focus[0] = play;
        focus[1] = chapters;
        focus[2] = recap;
        focus[3] = subtitlesButton;
        focus[4] = help;
        focus[5] = all;
        for (int i = 0; i < homeArcs.size(); i++) {
            Arc arc = homeArcs.get(i);
            View card = arcCard(arc);
            LayoutParams params = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
            if (i > 0) params.leftMargin = dp(12);
            cards.addView(card, params);
            focus[i + 6] = card;
        }
        wireHomeFocus(focus);
        View selected = focus[Math.min(rememberedFocus, focus.length - 1)];
        (selected == null ? play : selected).requestFocus();
    }

    private void addHomeAction(LinearLayout column, Button button, int height, boolean secondRow) {
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, dp(height));
        if (secondRow) params.topMargin = dp(7);
        button.setTextSize(secondRow ? 15 : 17);
        column.addView(button, params);
    }

    private void showHelp(int page) {
        helpOpen = true;
        removeAllViews();
        FrameLayout screen = new FrameLayout(getContext());
        addView(screen, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        screen.addView(image(getResources().getDrawable(R.drawable.help_poneglyph, getContext().getTheme())),
                new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        overlay(screen, GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x660b1525, 0x220b1525, 0x000b1525});

        int screenWidth = getResources().getConfiguration().screenWidthDp;
        boolean compact = getResources().getConfiguration().screenHeightDp < 430;
        LinearLayout content = column();
        FrameLayout.LayoutParams panel = new FrameLayout.LayoutParams(dp(screenWidth * 54 / 100),
                LayoutParams.MATCH_PARENT);
        panel.leftMargin = dp(screenWidth * 8 / 100);
        panel.topMargin = dp(compact ? 31 : 50);
        panel.bottomMargin = panel.topMargin;
        screen.addView(content, panel);

        content.addView(text("Cómo funciona", compact ? 24 : 34, TEXT, true));
        String[] section = HELP_PAGES[page];
        LinearLayout details = column();
        details.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(details, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        details.addView(text((page + 1) + "/" + HELP_PAGES.length + "  ·  " + section[0],
                compact ? 17 : 22, FOCUSED, true));
        for (int i = 1; i < section.length; i++) {
            addWithTopMargin(details, text(section[i], compact ? 15 : 19, TEXT, false), compact ? 6 : 10);
        }
        LinearLayout actions = new LinearLayout(getContext());
        content.addView(actions);
        Button previous = button("Anterior", false, () -> showHelp(page - 1));
        Button close = button("Volver al inicio", false, () -> showHome(homeFocus));
        Button next = button("Siguiente", true, () -> showHelp(page + 1));
        if (page > 0) actions.addView(previous, new LayoutParams(0, dp(compact ? 36 : 44), 1));
        actions.addView(close, new LayoutParams(0, dp(compact ? 36 : 44), 1.4f));
        if (page + 1 < HELP_PAGES.length) actions.addView(next, new LayoutParams(0, dp(compact ? 36 : 44), 1));
        for (int i = 0; i < actions.getChildCount(); i++) {
            Button control = (Button) actions.getChildAt(i);
            control.setId(View.generateViewId());
            control.setTextSize(compact ? 13 : 16);
            if (i > 0) {
                ((LayoutParams) control.getLayoutParams()).leftMargin = dp(8);
                linkHorizontal(actions.getChildAt(i - 1), control);
            }
        }
        (page + 1 < HELP_PAGES.length ? next : close).requestFocus();
    }

    private void playFromHome() {
        long lastViewed = preferences.getLong(LAST_VIEWED, 0);
        long now = System.currentTimeMillis();
        String offer = current.id + "@" + lastViewed;
        if (!watched.contains(current.id) && !offer.equals(preferences.getString(LAST_RECAP_OFFER, null))) {
            List<Recaps.Entry> entries = recaps.before(catalog, current, watched, Recaps.automaticLimit(now, lastViewed));
            if (!entries.isEmpty()) {
                preferences.edit().putString(LAST_RECAP_OFFER, offer).apply();
                showRecap(current, entries, -1);
                return;
            }
        }
        play(current);
    }

    private void showRecap(Episode target, List<Recaps.Entry> entries, int page) {
        recapOpen = true;
        removeAllViews();
        FrameLayout screen = new FrameLayout(getContext());
        addView(screen, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addBackdrop(screen, target.arc);
        overlay(screen, GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xf20b1525, 0xee0b1525, 0x860b1525});

        boolean compact = getResources().getConfiguration().screenHeightDp < 420;
        int verticalPadding = dp(compact ? 16 : 24);
        LinearLayout content = column();
        content.setPadding(dp(32), verticalPadding, dp(32), verticalPadding);
        screen.addView(content, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        content.addView(text("Anteriormente en One Piece", compact ? 29 : 34, TEXT, true));
        addWithTopMargin(content, text(target.arc.title + " · " + chapterLabel(target), 18, FOCUSED, false), 7);

        LinearLayout story = column();
        story.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(story, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        int pages = Math.min(entries.size(), 3);
        if (page < 0) {
            long days = Recaps.daysSinceViewing(System.currentTimeMillis(), preferences.getLong(LAST_VIEWED, 0));
            String title = days >= 30 ? "Hace al menos un mes que dejaste la serie." : "¿Quieres recordar qué pasó?";
            story.addView(text(title, 27, TEXT, true));
            String detail = entries.size() == 1 ? "Resumen del último capítulo visto"
                    : "Resumen de los últimos " + entries.size() + " capítulos vistos";
            addWithTopMargin(story, text(detail, 20, MUTED, false), 10);
        } else {
            int first = (page * entries.size() + pages - 1) / pages;
            int end = ((page + 1) * entries.size() + pages - 1) / pages;
            Recaps.Entry firstEntry = entries.get(first);
            Recaps.Entry lastEntry = entries.get(end - 1);
            boolean mixedArcs = firstEntry.arc != lastEntry.arc;
            if (!mixedArcs) {
                String scope = end - first == 1 ? "Capítulo " + firstEntry.chapter
                        : "Capítulos " + firstEntry.chapter + "–" + lastEntry.chapter;
                if (firstEntry.arc != target.arc) scope = firstEntry.arc.title + " · " + scope;
                story.addView(text(scope, 17, FOCUSED, true));
            }
            for (Recaps.Entry entry : entries.subList(first, end)) {
                if (mixedArcs) addWithTopMargin(story, text(entry.arc.title + " · Capítulo " + entry.chapter,
                        17, FOCUSED, true), 8);
                TextView paragraph = text(entry.text, compact ? 19 : 23, TEXT, false);
                paragraph.setMaxWidth(dp(690));
                paragraph.setLineSpacing(dp(4), 1f);
                LayoutParams entryParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                entryParams.topMargin = dp(mixedArcs ? 4 : 13);
                story.addView(paragraph, entryParams);
            }
        }

        LinearLayout actions = new LinearLayout(getContext());
        content.addView(actions);
        String startLabel = (position(target) == null ? "Empezar capítulo " : "Continuar capítulo ") + target.number;
        Button start = button(startLabel, page < 0 || page + 1 == pages, () -> {
            showHome(0);
            play(target);
        });
        if (page + 1 < pages) {
            Button next = button(page < 0 ? "Ver resumen" : "Siguiente", page >= 0,
                    () -> showRecap(target, entries, page + 1));
            actions.addView(next, new LayoutParams(dp(166), dp(48)));
            LayoutParams startParams = new LayoutParams(dp(215), dp(48));
            startParams.leftMargin = dp(12);
            actions.addView(start, startParams);
            next.setId(View.generateViewId());
            start.setId(View.generateViewId());
            next.setNextFocusRightId(start.getId());
            start.setNextFocusLeftId(next.getId());
            if (page >= 0) next.requestFocus();
            else start.requestFocus();
        } else {
            actions.addView(start, new LayoutParams(dp(215), dp(48)));
            start.requestFocus();
        }
    }

    private static List<Arc> recentArcs(List<Arc> arcs, Arc currentArc) {
        int currentPosition = arcs.indexOf(currentArc);
        int firstVisible = Math.max(0, currentPosition - HOME_ARC_LIMIT + 1);
        return arcs.subList(firstVisible, currentPosition + 1);
    }

    private void addBackdrop(FrameLayout screen, Arc arc) {
        Drawable art = illustration(arc, false);
        if (art == null) {
            View gradient = new View(getContext());
            gradient.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{BACKGROUND, 0xff22314b, BACKGROUND}));
            screen.addView(gradient, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            return;
        }
        LinearLayout area = column();
        screen.addView(area, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        FrameLayout hero = new FrameLayout(getContext());
        area.addView(hero, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 72));
        area.addView(new View(getContext()), new LayoutParams(LayoutParams.MATCH_PARENT, 0, 28));
        hero.addView(image(art), new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        overlay(hero, GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{BACKGROUND, 0xdc0b1525, 0x2c0b1525, 0x000b1525});
        overlay(hero, GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x400b1525, 0x000b1525, 0x080b1525, BACKGROUND});
    }

    private void overlay(FrameLayout frame, GradientDrawable.Orientation direction, int[] colors) {
        View shade = new View(getContext());
        shade.setBackground(new GradientDrawable(direction, colors));
        frame.addView(shade, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    private View arcCard(Arc arc) {
        LinearLayout card = column();
        card.setFocusable(true);
        card.setClickable(true);
        card.setContentDescription(arc.title);
        card.setPadding(dp(3), dp(3), dp(3), dp(3));
        card.setBackground(focusBackground(PANEL, GOLD, PANEL));
        card.setClipToOutline(true);
        ImageView cover = image(illustration(arc, false));
        card.addView(cover, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        TextView name = text(arc.title, 18, TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setPadding(dp(12), 0, dp(6), 0);
        card.addView(name, new LayoutParams(LayoutParams.MATCH_PARENT, dp(37)));
        card.setOnClickListener(view -> showChapters(arc, false));
        return card;
    }

    private void wireHomeFocus(View[] controls) {
        for (int i = 0; i < controls.length; i++) {
            if (controls[i] == null) continue;
            final int position = i;
            controls[i].setId(View.generateViewId());
            controls[i].setOnFocusChangeListener((view, focused) -> {
                if (focused) homeFocus = position;
            });
        }
        View play = controls[0], chapters = controls[1], recap = controls[2], subtitles = controls[3];
        View help = controls[4], all = controls[5];
        View firstCard = controls[6], lastCard = controls[controls.length - 1];
        linkHorizontal(play, chapters);
        chapters.setNextFocusRightId(all.getId());
        play.setNextFocusUpId(help.getId());
        linkVertical(help, chapters);
        linkVertical(chapters, subtitles);
        if (recap != null) linkHorizontal(recap, subtitles);
        else subtitles.setNextFocusLeftId(play.getId());
        linkHorizontal(subtitles, all);
        if (recap != null) linkVertical(play, recap);
        linkVertical(recap == null ? play : recap, firstCard);
        subtitles.setNextFocusDownId(controls[Math.min(7, controls.length - 1)].getId());
        all.setNextFocusUpId(help.getId());
        all.setNextFocusDownId(lastCard.getId());
        for (int i = 7; i < controls.length; i++) {
            linkHorizontal(controls[i - 1], controls[i]);
            controls[i].setNextFocusUpId((i == controls.length - 1 ? all : subtitles).getId());
        }
    }

    private void linkHorizontal(View left, View right) {
        left.setNextFocusRightId(right.getId());
        right.setNextFocusLeftId(left.getId());
    }

    private void linkVertical(View above, View below) {
        above.setNextFocusDownId(below.getId());
        below.setNextFocusUpId(above.getId());
    }

    boolean back() {
        if (browsing != null && returnToArcs) showArcs(browsing);
        else if (isReading() || browsing != null || showingArcs) showHome(homeFocus);
        else return false;
        return true;
    }

    private void showArcs(Arc selected) {
        browsing = null;
        showingArcs = true;
        prepareList();
        addWithTopMargin(this, text("Arcos", 34, TEXT, true), 6);
        addWithTopMargin(this, text(PROGRESS_HINT, 16, MUTED, false), 4);
        List<Arc> arcs = catalog.arcs();
        List<String> labels = new ArrayList<>();
        for (Arc arc : arcs) labels.add(arc.title);
        ListView list = list(new ArrayAdapter<String>(getContext(), android.R.layout.simple_list_item_1, labels) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                TextView row = (TextView) super.getView(position, recycled, parent);
                row.setTextColor(TEXT);
                row.setTextSize(19);
                row.setMinHeight(dp(51));
                row.setPadding(dp(19), dp(6), dp(16), dp(6));
                row.setBackground(rounded(PANEL, BORDER, 1));
                Drawable thumbnail = illustration(arcs.get(position), true);
                if (thumbnail != null) thumbnail.setBounds(0, 0, dp(72), dp(40));
                row.setCompoundDrawablePadding(dp(13));
                row.setCompoundDrawablesRelative(thumbnail, null, null, null);
                return row;
            }
        }, Math.max(0, arcs.indexOf(selected)));
        list.setOnItemClickListener((parent, row, position, id) -> showChapters(arcs.get(position), true));
        bindProgressOptions(list, position -> showArcProgressOptions(arcs.get(position)));
    }

    private void showChapters(Arc arc, boolean fromArcs) {
        showChapters(arc, fromArcs, current.arc == arc ? current.item : 0);
    }

    private void showChapters(Arc arc, boolean fromArcs, int selected) {
        browsing = arc;
        showingArcs = false;
        returnToArcs = fromArcs;
        prepareList();

        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels = column();
        labels.addView(text(arc.title, 32, TEXT, true));
        addWithTopMargin(labels, text("Capítulos    ·    " + PROGRESS_HINT, 16, MUTED, false), 4);
        header.addView(labels, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        Drawable cover = illustration(arc, true);
        if (cover != null) header.addView(image(cover), new LayoutParams(dp(165), dp(83)));
        addWithTopMargin(this, header, 5);

        ListView list = list(new ArrayAdapter<Episode>(getContext(), 0, arc.episodes) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                ChapterRow row = recycled instanceof ChapterRow ? (ChapterRow) recycled : new ChapterRow();
                row.bind(arc.episodes.get(position));
                return row;
            }
        }, selected);
        list.setOnItemClickListener((parent, row, position, id) -> play(arc.episodes.get(position)));
        bindProgressOptions(list, position -> showChapterProgressOptions(arc.episodes.get(position), fromArcs));
    }

    private void bindProgressOptions(ListView list, IntConsumer open) {
        list.setOnKeyListener((view, code, event) -> {
            int selected = list.getSelectedItemPosition();
            if ((code != KeyEvent.KEYCODE_DPAD_RIGHT && code != KeyEvent.KEYCODE_MENU) || selected < 0) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) open.accept(selected);
            return true;
        });
        list.setOnItemLongClickListener((parent, row, position, id) -> {
            open.accept(position);
            return true;
        });
    }

    private void showChapterProgressOptions(Episode episode, boolean fromArcs) {
        String label = chapterLabel(episode);
        Runnable refresh = () -> showChapters(episode.arc, fromArcs, episode.item);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        List<Episode> chapter = Collections.singletonList(episode);
        boolean inProgress = position(episode, false) != null || position(episode, true) != null;
        boolean seen = watched.contains(episode.id);
        if (!seen) {
            labels.add("Marcar como visto");
            actions.add(() -> {
                Runnable mark = () -> {
                    updateWatched(chapter, true, null);
                    refresh.run();
                };
                if (inProgress) confirmProgressChange("Marcar como visto", "Se borrará la posición guardada de "
                        + label.toLowerCase(Locale.ROOT) + ".", mark);
                else mark.run();
            });
        }
        if (seen || inProgress) {
            labels.add("Marcar como no visto");
            actions.add(() -> confirmProgressChange("Marcar como no visto", "Se reiniciará el progreso de "
                    + label.toLowerCase(Locale.ROOT) + " en los dos idiomas.", () -> {
                updateWatched(chapter, false, null);
                refresh.run();
            }));
        }
        List<Episode> inArc = catalog.before(episode, true);
        List<Episode> inSeries = catalog.before(episode, false);
        if (!inArc.isEmpty()) {
            labels.add("Marcar anteriores de este arco como vistos");
            actions.add(() -> markPrevious(episode, inArc, "de este arco", refresh));
        }
        if (inSeries.size() > inArc.size()) {
            labels.add("Marcar todos los anteriores como vistos");
            actions.add(() -> markPrevious(episode, inSeries, "de la serie", refresh));
        }
        new AlertDialog.Builder(getContext())
                .setTitle(episode.arc.title + " · " + label)
                .setItems(labels.toArray(new String[0]), (dialog, index) -> actions.get(index).run())
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void markPrevious(Episode episode, List<Episode> previous, String scope, Runnable refresh) {
        confirmProgressChange("Marcar anteriores como vistos",
                "Se marcarán como vistos los capítulos anteriores " + scope + " y se borrarán sus posiciones guardadas. "
                        + "Podrás continuar en " + episode.arc.title + " · " + chapterLabel(episode) + ".", () -> {
                    updateWatched(previous, true, episode);
                    refresh.run();
                });
    }

    private void showArcProgressOptions(Arc arc) {
        if (arc.episodes.isEmpty()) return;
        Episode resumeHere = current.arc == arc ? arc.episodes.get(0) : null;
        String message = "Se borrarán las marcas de visto y las posiciones guardadas de " + arc.title + ".";
        if (resumeHere != null) message += " Al continuar, empezarás por el primer capítulo de este arco.";
        confirmProgressChange("Marcar arco como no visto", message, () -> {
            updateWatched(arc.episodes, false, resumeHere);
            showArcs(arc);
        });
    }

    private void confirmProgressChange(String title, String message, Runnable action) {
        AlertDialog dialog = new AlertDialog.Builder(getContext())
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Confirmar", (window, button) -> action.run())
                .show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }

    private void updateWatched(List<Episode> episodes, boolean seen, Episode resumeHere) {
        recordWatchedChanges(preferences.edit(), watched, episodes, seen, resumeHere);
        if (resumeHere != null) current = resumeHere;
    }

    static void recordWatchedChanges(SharedPreferences.Editor editor, Set<String> watched, List<Episode> episodes,
                                     boolean seen, Episode resumeHere) {
        editor.remove(LAST_RECAP_OFFER);
        for (Episode episode : episodes) {
            if (seen) watched.add(episode.id);
            else watched.remove(episode.id);
            editor.remove(positionKey(episode, false)).remove(positionKey(episode, true));
        }
        if (resumeHere != null) editor.putString("current", resumeHere.id);
        editor.putStringSet("watched", new HashSet<>(watched)).apply();
    }

    private void prepareList() {
        removeAllViews();
        setPadding(dp(32), dp(20), dp(32), dp(20));
        addView(text("One Pace TV", 19, FOCUSED, true));
    }

    private void play(Episode episode) {
        onPlay.open(episode);
    }

    private ListView list(ListAdapter adapter, int selected) {
        ListView list = new ListView(getContext());
        list.setDivider(new ColorDrawable(BACKGROUND));
        list.setDividerHeight(dp(5));
        list.setSelector(rounded(0x1affba45, GOLD, 2));
        list.setDrawSelectorOnTop(true);
        list.setAdapter(adapter);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1);
        params.topMargin = dp(12);
        addView(list, params);
        list.setSelection(selected);
        list.requestFocus();
        return list;
    }

    private final class ChapterRow extends LinearLayout {
        private final TextView label;
        private final ProgressBar bar;

        ChapterRow() {
            super(CatalogScreen.this.getContext());
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(19), dp(8), dp(16), dp(8));
            setMinimumHeight(dp(54));
            setBackground(rounded(PANEL, BORDER, 1));
            label = text("", 19, TEXT, false);
            addView(label, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            bar = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(EpisodeProgress.BAR_MAX);
            bar.setPadding(0, 0, 0, 0);
            LayerDrawable paint = new LayerDrawable(new Drawable[]{
                    rounded(BORDER, BORDER, 0),
                    new ClipDrawable(rounded(GOLD, GOLD, 0), Gravity.START, ClipDrawable.HORIZONTAL)
            });
            paint.setId(0, android.R.id.background);
            paint.setId(1, android.R.id.progress);
            bar.setProgressDrawable(paint);
            bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams track = new LayoutParams(LayoutParams.MATCH_PARENT, dp(4));
            track.topMargin = dp(6);
            addView(bar, track);
        }

        void bind(Episode episode) {
            EpisodeProgress progress = position(episode);
            boolean seen = watched.contains(episode.id);
            Source source = playbackSource(episode);
            String detail = chapterLabel(episode) + "  ·  " + source.quality;
            if (prefersSpanish()) detail += source.spanish() ? "  ·  Español" : "  ·  Solo inglés";
            if (progress != null) detail += "  ·  A medias  ·  " + progress.timeLabel();
            else if (seen) detail += "  ·  Visto";
            label.setText(detail);
            bar.setProgress(progress != null ? progress.barProgress() : seen ? EpisodeProgress.BAR_MAX : 0);
        }
    }

    private Button button(String label, boolean primary, Runnable action) {
        Button button = new Button(getContext());
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(18);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(6), 0, dp(6), 0);
        int[][] states = {{android.R.attr.state_focused}, {}};
        button.setTextColor(new ColorStateList(states, new int[]{BACKGROUND, primary ? BACKGROUND : TEXT}));
        button.setBackground(focusBackground(FOCUSED, GOLD, primary ? 0xffffd999 : PANEL));
        button.setBackgroundTintList(null);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private StateListDrawable focusBackground(int focusFill, int focusStroke, int normal) {
        StateListDrawable drawable = new StateListDrawable();
        drawable.addState(new int[]{android.R.attr.state_focused}, rounded(focusFill, focusStroke, 3));
        drawable.addState(new int[0], rounded(normal, BORDER, 1));
        return drawable;
    }

    private GradientDrawable rounded(int color, int border, int thickness) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(8));
        drawable.setStroke(dp(thickness), border);
        return drawable;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        return column;
    }

    private void addWithTopMargin(LinearLayout parent, View child, int margin) {
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }

    private TextView text(String label, int size, int color, boolean bold) {
        TextView view = new TextView(getContext());
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private ImageView image(Drawable artwork) {
        ImageView view = new ImageView(getContext());
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setImageDrawable(artwork);
        view.setBackgroundColor(PANEL);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    private Drawable illustration(Arc arc, boolean thumbnail) {
        if (!arc.cover.isEmpty()) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = thumbnail ? 4 : 1;
            Bitmap cover = BitmapFactory.decodeFile(CatalogRefresher.coverFile(getContext(), arc.cover).getPath(), options);
            if (cover != null) return new BitmapDrawable(getResources(), cover);
        }
        String name = "arc_" + arc.artworkList.toLowerCase(Locale.ROOT);
        if (thumbnail) name += "_thumb";
        int resource = getResources().getIdentifier(name, "drawable", getContext().getPackageName());
        return resource == 0 ? null : getContext().getDrawable(resource);
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private static String chapterLabel(Episode episode) {
        return String.format(Locale.ROOT, "Capítulo %02d", episode.number);
    }
}
