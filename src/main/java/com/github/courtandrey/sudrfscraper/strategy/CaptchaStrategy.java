package com.github.courtandrey.sudrfscraper.strategy;

import com.github.courtandrey.sudrfscraper.configuration.searchrequest.Instance;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.SearchRequest;
import com.github.courtandrey.sudrfscraper.exception.CaptchaException;
import com.github.courtandrey.sudrfscraper.service.CaptchaPropertiesConfigurator;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.CourtConfiguration;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.Issue;
import com.github.courtandrey.sudrfscraper.service.logger.LoggingLevel;
import com.github.courtandrey.sudrfscraper.service.logger.Message;
import com.github.courtandrey.sudrfscraper.service.logger.SimpleLogger;
import org.jsoup.nodes.Document;
import org.openqa.selenium.TimeoutException;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Arrays;

import static com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.Issue.*;

public class CaptchaStrategy extends ConnectionSUDRFStrategy {
    /** One captcha at a time: the dialog and the remembered answer are shared by all courts. */
    private static final Object CAPTCHA_DIALOG = new Object();

    private boolean didWellItWorkedOnceUsed = false;
    public CaptchaStrategy(CourtConfiguration cc) {
        super(cc);
    }

    int captchaInLoop = 0;

    int prevNum = 1;
    int prevSrvNum = 1;

    @Override
    public void run() {
        if (doneBySearch()) return;
        synchronized (CAPTCHA_DIALOG) {
            search();
        }
    }

    /**
     * If the mark is old, sends the search once without a captcha. A court that answers it has
     * dropped the captcha: the ordinary search does the work, and true is returned.
     */
    protected boolean doneBySearch() {
        if (!cc.needsCaptchaCheck(LocalDate.now()) || !answersWithoutCaptcha()) return false;
        cc.markCaptcha(false, LocalDate.now());
        PrimaryStrategy search = new PrimaryStrategy(cc);
        search.run();
        // Another form of the same court may still ask.
        if (cc.isHasCaptcha()) {
            cc.setIssue(null);
            return false;
        }
        resultCases = search.getResultCases();
        issue = search.issue;
        finalIssue = search.finalIssue;
        return true;
    }

    private boolean answersWithoutCaptcha() {
        Instance instance = Arrays.stream(request.getInstanceList()).filter(this::checkArticleAndInstance).findFirst().orElse(null);
        if (instance == null) return false;
        createUrls(instance);
        for (String url : urls) {
            try {
                Document answer = ((GeneralParser) parser).connector.getDocument(url.replaceAll("&captcha(id)?=[^&]*", ""));
                Issue answered = identifier.checkText(answer.text(), cc.getConnection());
                if (answered == Issue.CAPTCHA) {
                    cc.markCaptcha(true, LocalDate.now());
                    return false;
                }
                // Stricter than the search itself: a form or an error page must not pass for an answer.
                if (answered == Issue.NOT_FOUND_CASE || answer.text().contains("Всего по запросу найдено")) return true;
            } catch (IOException e) {
                SimpleLogger.log(LoggingLevel.INFO, "Captcha not checked: " + cc.getName() + ": " + e.getMessage());
            }
        }
        return false;
    }

    private void search() {
        for (Instance i: SearchRequest.getInstance().getInstanceList()) {
            currentInstance = i;
            if (!checkArticleAndInstance(i)) continue;
            upperRun(i);
            clear();
            issue = null;
            timeToStopRotatingPage = false;
            indexUrl = 0;
        }
        finish();
    }

    private void upperRun(Instance i) {
        try {
            createUrls(i);
            for (indexUrl = 0; indexUrl < urls.length; indexUrl++) {
                super.run();
                if (issue == Issue.CAPTCHA && !(finalIssue == NOT_FOUND_CASE && indexUrl > 0)) {
                    if (captchaInLoop == 5 && page_num == prevNum && srv_num == prevSrvNum) {
                        if (indexUrl + 1 == urls.length) {
                            finalIssue = Issue.compareAndSetIssue(LOOPED_CAPTCHA,finalIssue);
                            break;
                        }
                        else {
                            captchaInLoop = 0;
                            continue;
                        }
                    } else if (captchaInLoop == 5){
                        captchaInLoop = 0;
                    }

                    prevNum = page_num;
                    prevSrvNum = srv_num;
                    captchaInLoop += 1;
                    issue = null;
                    timeToStopRotatingSrv = false;

                    CaptchaPropertiesConfigurator.configureCaptcha(cc, didWellItWorkedOnceUsed,cc.getConnection(),i);

                    didWellItWorkedOnceUsed = true;

                    String url = urls[indexUrl];

                    createUrls(i);
                    refreshUrls();

                    if (!url.equals(urls[indexUrl])) {
                        indexUrl = indexUrl - 1;
                    } else {
                        clear();
                        captchaInLoop = 0;
                    }
                }
                else if (finalIssue == SUCCESS) {
                    indexUrl += 1;
                    break;
                }
                else {
                    captchaInLoop = 0;
                    clear();
                }
            }
            indexUrl -= 1;
        }

        catch (InterruptedException e) {
            SimpleLogger.log(LoggingLevel.ERROR, String.format(Message.EXCEPTION_OCCURRED.toString(),e));
            finalIssue = Issue.ERROR;
        }
        catch (TimeoutException e) {
            finalIssue = Issue.CONNECTION_ERROR;
        }
        catch (CaptchaException e) {
            finalIssue = Issue.CAPTCHA_NOT_CONFIGURABLE;
        }
    }

    private void refreshUrls() {
        for (int i = 0; i< urls.length; i++) {
            urls[i] = urls[i].replace("page="+1,"page="+page_num);
            urls[i] = urls[i].replace("srv_num="+1,"srv_num="+srv_num);
            urls[i] = urls[i].replace("num_build="+1,"num_build="+(build));
        }
    }

}
