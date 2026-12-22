package com.github.courtandrey.sudrfscraper.strategy;

import com.github.courtandrey.sudrfscraper.configuration.ApplicationConfiguration;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.CourtConfiguration;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.SearchPattern;
import com.github.courtandrey.sudrfscraper.dump.model.Case;
import com.github.courtandrey.sudrfscraper.service.CasesPipeLine;
import com.github.courtandrey.sudrfscraper.service.CourtClient;
import com.github.courtandrey.sudrfscraper.service.SeleniumHelper;
import com.github.courtandrey.sudrfscraper.service.logger.LoggingLevel;
import com.github.courtandrey.sudrfscraper.service.logger.Message;
import com.github.courtandrey.sudrfscraper.service.logger.SimpleLogger;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

public abstract class ConnectorParser implements Parser{
    protected CourtConfiguration cc;
    private final RequestBuilder builder;
    protected final Connector connector;

    public ConnectorParser(CourtConfiguration cc) {
        connector = new Connector(cc);
        this.cc = cc;
        builder = new RequestBuilder(cc.getLevel());
    }

    String getRequestText(String url) throws IOException {
        return parseText(Jsoup.parse(CourtClient.getInstance().getPage(builder.get(url), 30*1000)));
    }

    String getSeleniumText(String href) {
        Document doc = Jsoup.parse(SeleniumHelper.getInstance().getPage(href,setWaitTime()));
        return parseText(doc);
    }

    private int setWaitTime() {
        if (cc.getSearchPattern() == SearchPattern.DEPRECATED_SECONDARY_PATTERN ||
                cc.getSearchPattern() == SearchPattern.SECONDARY_PATTERN) {
            return 3;
        } else {
            return 10;
        }
    }

    @Override
    public void scrapTextsAndFlush(Set<Case> resultCases, CasesPipeLine casesPipeLine) {
        Set<Case> chunk = new HashSet<>();
        String chunkSizeString = ApplicationConfiguration.getInstance().getProperty("dev.pipeline.chunk_size");
        int chunkSize = 10000;
        if (chunkSizeString != null) {
            try {
                chunkSize = Integer.parseInt(chunkSizeString);
            } catch (Exception ignored) {}
        }
        while (!resultCases.isEmpty()) {
            for (Case _case:resultCases) {
                chunk.add(_case);
                if (chunk.size() == chunkSize) {
                    break;
                }
            }
            SimpleLogger.log(LoggingLevel.INFO, String.format(Message.CHUNK.toString(),resultCases.size(),cc.getName()));
            chunk = scrapTexts(chunk);
            casesPipeLine.offer(chunk);
            resultCases.removeAll(chunk);
            chunk.clear();
        }
    }

    protected String cleanUp(String dirtyString) {
        dirtyString = dirtyString.replaceAll("\\s{2,}", "");
        dirtyString = dirtyString.replaceAll("\n+", "\n");
        dirtyString = dirtyString.replaceAll(" ","");
        return dirtyString.replaceAll("\u200B","");
    }
}
