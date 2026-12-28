# Privacy Policy: OpenAPI Companion

**Effective date:** 2026-12-01

OpenAPI Companion is a Gap Hunter Labs plugin for IntelliJ Platform IDEs.
This policy is short because the plugin's design makes it short: there
is nothing to disclose beyond what's below.

## What this plugin collects

**Nothing.** OpenAPI Companion does not collect, transmit, or sell
any data: no source code, no file contents, no usage analytics, no
telemetry, no personally identifiable information. The one way data about
this plugin can leave your machine is an error report about the plugin itself
that you send through the IDE: see **Error reports** below.

## What it keeps on your machine

To decide when to show its one-time rating prompt, the plugin keeps two values
in the IDE's own settings on your computer: whether you have answered the
prompt, and a list of up to 500 findings it has already counted. Each entry
in that list is a one-way fingerprint that cannot be turned back into a file
path. Versions before 2026.4.1 kept the file path and line of each finding
instead. 2026.4.1 and 2026.4.2 said they deleted that older list, but they
left it in place. Since 2026.4.3 the plugin deletes it the first time it
counts a finding, whether or not you have answered the prompt.
None of this is ever sent anywhere.

## Error reports (only if you send them)

OpenAPI Companion registers the IDE's standard JetBrains Marketplace error
reporter. When the IDE attributes an exception or a UI freeze to this plugin,
it can send a report to JetBrains Marketplace, where the plugin's author can
read it:

- Only when you send it from the IDE's error dialog, or when you have turned on
  automatic error reporting in the IDE settings.
- The IDE builds and sends the report, not this plugin. For an exception it
  carries the stack trace and the IDE and plugin versions; for a freeze, thread
  dumps and, when the IDE adds them, a performance snapshot and metrics; plus
  anything you write in the dialog.
- It is handled under JetBrains' privacy policy and the JetBrains Marketplace
  terms. I use these reports only to fix the plugin.

## Network access

**None from the plugin.** Error reports, when you send them, are sent by the IDE
(see above). OpenAPI Companion makes zero network calls during normal
operation. Every `$ref` resolution it performs runs entirely in-process,
inside your IDE, against files already on disk: a `$ref` in your project
never opens a file outside it, and one in a spec opened on its own only
reaches the files below that spec's folder. Nothing you write,
open, or edit is ever sent anywhere. An `http(s)://` `$ref` is never
fetched over the network: it is left without navigation and without a
warning.

The one narrow exception: this plugin is 100% Paid (no free tier), so
the IDE's built-in `LicensingFacade` validates a purchased license
locally against JetBrains' own licensing infrastructure, the same
mechanism every commercial JetBrains-ecosystem plugin uses, entirely
separate from and unrelated to the plugin's actual `$ref`-resolution
logic, which still never leaves your machine.

## Third parties

None. OpenAPI Companion has no third-party SDKs, no analytics libraries,
no ad networks, no external dependencies that phone home.

## Changes to this policy

If this ever changes, this file will be updated and the change will be
noted in the plugin's `CHANGELOG.md`.

## Contact

Questions about this policy: **contact@gaphunterlabs.com**
