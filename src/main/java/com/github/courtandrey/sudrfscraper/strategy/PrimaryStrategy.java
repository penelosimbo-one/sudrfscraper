package com.github.courtandrey.sudrfscraper.strategy;

import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.CourtConfiguration;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.Issue;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.Instance;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.SearchRequest;

import java.time.LocalDate;
import java.util.HashSet;

/** Uses the search form of a court that is not known to ask for a captcha. */
public class PrimaryStrategy extends ConnectionSUDRFStrategy {

    private boolean captchaAsked = false;

    public PrimaryStrategy(CourtConfiguration cc) {
        super(cc);
    }

    @Override
    public void run() {
        for (Instance i: SearchRequest.getInstance().getInstanceList()) {
            currentInstance = i;
            if (!checkArticleAndInstance(i)) continue;
            createUrls(i);
            iterateThroughUrls();
            clear();
            issue = null;
            timeToStopRotatingPage = false;
            indexUrl = 0;
            if (captchaAsked) break;
        }
        if (captchaAsked) {
            // The next lap reads the court as one with a captcha, from the beginning. Before, the
            // answer was lost here and the court ended both laps with "Error occurred".
            resultCases = new HashSet<>();
            cc.markCaptcha(true, LocalDate.now());
            finalIssue = Issue.CAPTCHA;
        } else if (Issue.isGoodIssue(finalIssue)) {
            cc.markCaptcha(false, LocalDate.now());
        }
        finish();
    }

    private void iterateThroughUrls() {
        for (; indexUrl < urls.length; indexUrl++) {
            super.run();
            if (issue == Issue.CAPTCHA) {
                captchaAsked = true;
                return;
            }
            if (finalIssue == Issue.SUCCESS) {
                indexUrl++;
                break;
            } else {
                clear();
            }
        }
        --indexUrl;
    }

}
