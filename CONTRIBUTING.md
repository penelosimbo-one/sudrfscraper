# Contributing

Pull requests are welcome, in Russian or English. For a bigger change, open a draft first.

- Build and test: `mvn package -Dtest='!SudrfscraperApplicationTests'` (Java 17). The excluded
  class polls the real court sites; run it only on purpose.
- **Never commit case data.** Result files, logs and links to case cards name real people. In
  tests use an invented court, as `HearingListStrategyTest` does.
- Keep the shared request pace (`RequestPacer`): all the courts sit behind one server.
- Captcha solving, by hand-off to a paid service or otherwise, is not accepted.
- `scripts/check_contents.sh origin/master..HEAD` looks for secrets and case data before you
  push. It needs [gitleaks](https://github.com/gitleaks/gitleaks). CI runs the same script.
- What is known to be broken is in [KNOWN_ISSUES.md](KNOWN_ISSUES.md).
