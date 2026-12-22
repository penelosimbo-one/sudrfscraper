package com.github.courtandrey.sudrfscraper.strategy;

import com.github.courtandrey.sudrfscraper.configuration.ApplicationConfiguration;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.CourtConfiguration;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.Issue;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.SearchPattern;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.Instance;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.SearchRequest;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.article.AdminArticle;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.article.Article;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.article.CASArticle;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.article.CivilArticle;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.article.CriminalArticle;
import com.github.courtandrey.sudrfscraper.dump.model.Case;
import com.github.courtandrey.sudrfscraper.dump.model.LinkType;
import com.github.courtandrey.sudrfscraper.service.SoftStrictFilterer;
import com.github.courtandrey.sudrfscraper.service.logger.LoggingLevel;
import com.github.courtandrey.sudrfscraper.service.logger.SimpleLogger;
import org.jsoup.nodes.Document;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds cases in courts whose search form asks for a captcha, without the search form.
 * <p>
 * The court also publishes, with no captcha, the list of cases heard on a given date. A case is
 * decided at a hearing, so the lists of all the days of the period contain the cases decided in
 * it. The captcha itself is not touched. The price is one request per court per day, where the
 * search needs a few requests for any period.
 * <p>
 * If the court gives no list at all, the search with a person entering the captcha is used, as
 * before. The same goes for requests the lists cannot answer, see {@link #isApplicable}.
 */
public class HearingListStrategy extends CaptchaStrategy {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final String LIST_URL = "/modules.php?name=sud_delo&srv_num=1&H_date=";

    // "КАТЕГОРИЯ: a → b → c ИСТЕЦ(ЗАЯВИТЕЛЬ): ... ОТВЕТЧИК: ...", in CAS rows "АДМ. ИСТЕЦ: ..."
    private static final Pattern CATEGORY =
            Pattern.compile("^\\s*КАТЕГОРИЯ:(.*?)(?:\\s(?:АДМ\\.\\s*)?[А-ЯЁ]{4,}(?:\\([А-ЯЁ ]+\\))?:.*)?$");

    private final HearingListParser listParser;
    private final SoftStrictFilterer.SoftStrictMode articleMode;

    public HearingListStrategy(CourtConfiguration cc) {
        super(cc);
        listParser = new HearingListParser(cc, request.getField());
        String mode = ApplicationConfiguration.getInstance().getProperty("cases.article_filter");
        SoftStrictFilterer.SoftStrictMode parsed = mode == null ? null : SoftStrictFilterer.SoftStrictMode.parseMode(mode);
        articleMode = parsed == null ? SoftStrictFilterer.SoftStrictMode.SOFT_MODE : parsed;
    }

    /**
     * The lists are read by result date and by the article or category written in the row, first
     * instance only. Courts with several buildings (VNKOD_PATTERN) use another page layout.
     */
    static boolean isApplicable(CourtConfiguration cc, SearchRequest request, String enabled) {
        if (enabled != null && enabled.trim().equalsIgnoreCase("false")) return false;
        if (cc.getConnection() != Connection.REQUEST || cc.getSearchPattern() != SearchPattern.PRIMARY_PATTERN) return false;
        if (request.getResultDateFrom() == null || request.getResultDateTill() == null) return false;
        if (request.getEntryDateFrom() != null || request.getEntryDateTill() != null
                || request.getPublishedDateTill() != null) return false;
        Instance[] instances = request.getInstanceList();
        if (instances == null || instances.length != 1 || instances[0] != Instance.FIRST) return false;
        Article article = request.getArticle();
        if (article instanceof CriminalArticle criminal) return criminal.getLetter() == 0;
        if (article instanceof AdminArticle admin) return admin.getSubPart() == 0;
        return article == null || article instanceof CivilArticle || article instanceof CASArticle;
    }

    public static boolean isApplicable(CourtConfiguration cc, SearchRequest request) {
        return isApplicable(cc, request, ApplicationConfiguration.getInstance().getProperty("dev.captcha.hearing_lists"));
    }

    @Override
    public void run() {
        currentInstance = Instance.FIRST;
        List<LocalDate> days = days(request.getResultDateFrom(), request.getResultDateTill(), LocalDate.now());
        SimpleLogger.log(LoggingLevel.INFO, "Court " + cc.getName() + " has a captcha, reading hearing lists for "
                + days.size() + " days instead of the search");
        Map<String, Case> listed = new LinkedHashMap<>();
        List<LocalDate> unread = new ArrayList<>(days);
        // The second pass is for days lost to a passing error.
        for (int pass = 0; pass < 2 && !unread.isEmpty(); pass++) {
            List<LocalDate> failed = readDays(unread, listed);
            if (failed.size() == days.size()) break;
            unread = failed;
        }
        if (!days.isEmpty() && unread.size() == days.size()) {
            SimpleLogger.log(LoggingLevel.WARNING, "Court " + cc.getName() + " gives no hearing lists, using the search with a captcha");
            super.run();
            return;
        }
        if (!unread.isEmpty()) {
            SimpleLogger.log(LoggingLevel.WARNING, "INCOMPLETE: court " + cc.getName() + ", hearing lists not read for: " + unread);
        }
        collectDecided(listed);
        urls = new String[]{cc.getSearchString() + LIST_URL + request.getResultDateFrom()};
        issue = resultCases.isEmpty() ? Issue.NOT_FOUND_CASE : Issue.SUCCESS;
        finalIssue = issue;
        finish();
    }

    static List<LocalDate> days(String from, String till, LocalDate today) {
        LocalDate last = LocalDate.parse(till, DATE);
        if (last.isAfter(today)) last = today;
        List<LocalDate> days = new ArrayList<>();
        // Weekends too: courts do sit on them, and a silent gap is worse than an extra request.
        for (LocalDate day = LocalDate.parse(from, DATE); !day.isAfter(last); day = day.plusDays(1)) days.add(day);
        return days;
    }

    /** Returns the days that could not be read. Stops early if none of the first three could. */
    private List<LocalDate> readDays(List<LocalDate> days, Map<String, Case> listed) {
        List<LocalDate> failed = new ArrayList<>();
        for (LocalDate day : days) {
            if (failed.size() == 3 && failed.equals(days.subList(0, 3)) && days.size() > 3) return days;
            try {
                Document page = parser().connector.getDocument(cc.getSearchString() + LIST_URL + day.format(DATE));
                if (!HearingListParser.isHearingList(page)) {
                    failed.add(day);
                    continue;
                }
                for (Case _case : listParser.parse(page)) {
                    if (matchesArticle(_case, request.getArticle(), articleMode)) merge(listed, _case);
                }
            } catch (IOException e) {
                failed.add(day);
            }
        }
        return failed;
    }

    /** One case is heard on several days; the text link appears only on some of them. */
    static void merge(Map<String, Case> listed, Case _case) {
        Case known = listed.putIfAbsent(_case.getLinks().get(LinkType.META), _case);
        String text = _case.getLinks().get(LinkType.TEXT);
        if (known != null && text != null) known.addLink(LinkType.TEXT, text);
    }

    /**
     * The server filters by article and part in the ordinary search; here it is up to us. The mode
     * is the user's "cases.article_filter": the soft one takes 228.1 for a request of 228, as the
     * search does.
     */
    static boolean matchesArticle(Case _case, Article article, SoftStrictFilterer.SoftStrictMode mode) {
        // A request without an article may come as an empty one.
        if (article == null || article.isEmpty()) return true;
        if (article instanceof CivilArticle || article instanceof CASArticle) {
            return matchesCategory(_case.getNames(), article.getMainPart());
        }
        if (!new SoftStrictFilterer(article.getMainPart(), mode).test(_case)) return false;
        int part = article instanceof CriminalArticle criminal ? criminal.getPart()
                : article instanceof AdminArticle admin ? admin.getPart() : 0;
        return part == 0 || Pattern.compile("(?<!\\d)(?<!\\d\\.)" + Pattern.quote(article.getMainPart())
                + "\\s*,?\\s*ч\\.\\s*" + part + "(?![\\d.]*\\d)").matcher(_case.getNames()).find();
    }

    /**
     * The row holds the whole path of the category tree, so any level of it, or a part of a name,
     * can be asked for. Only the category is searched: the parties' names follow it in the cell.
     */
    static boolean matchesCategory(String info, String category) {
        if (info == null) return false;
        Matcher path = CATEGORY.matcher(info);
        return path.matches() && plain(path.group(1)).contains(plain(category));
    }

    /** The form's category names have stray double spaces, the lists do not. */
    private static String plain(String text) {
        return text.replaceAll("[\\s\\u00A0]+", " ").trim().toLowerCase(Locale.ROOT);
    }

    /** A hearing is not yet a decision: keeps the cases whose card has a result date in the period. */
    private void collectDecided(Map<String, Case> listed) {
        LocalDate from = LocalDate.parse(request.getResultDateFrom(), DATE);
        LocalDate till = LocalDate.parse(request.getResultDateTill(), DATE);
        int unknown = 0;
        for (Case _case : listed.values()) {
            Document card = parser().loadMeta(_case);
            if (card == null) {
                unknown++;
                continue;
            }
            HearingListParser.fillFromCard(_case, card);
            if (!isWithin(_case.getResultDate(), from, till)) continue;
            _case.setMetaLoaded(true);
            _case.setInstance(currentInstance.name());
            resultCases.add(_case);
        }
        if (unknown > 0) {
            SimpleLogger.log(LoggingLevel.WARNING, "INCOMPLETE: court " + cc.getName() + ", " + unknown + " case cards not read");
        }
    }

    static boolean isWithin(String date, LocalDate from, LocalDate till) {
        if (date == null) return false;
        try {
            LocalDate day = LocalDate.parse(date, DATE);
            return !day.isBefore(from) && !day.isAfter(till);
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private GeneralParser parser() {
        return (GeneralParser) parser;
    }
}
