# Reporting security issues

Use **Security → Report a vulnerability** on the project's GitHub page when
available. If you cannot see it, ask the maintainers for a private contact
without disclosing the issue. Do not submit sensitive details in an issue,
pull request, public build log or screen recording.

Include the commit, distribution (`community`, `portable` or `neronos`),
Android and WebView versions, relevant permissions, expected behavior and
what happened. Use a test account and synthetic data. Remove cookies,
messages, device identifiers, tokens, enrollment URLs and signing material.
Never attach a keystore, service account JSON or `.env`.

For changes to the WebView bridge, permission handling, device registration
or optional network worker, include the smallest regression test possible.
Do not sign untrusted contributions or supply production credentials to CI.
