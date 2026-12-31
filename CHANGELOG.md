<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# OpenAPI Companion Changelog

## [Unreleased]

## [2026.5.0]

### Added

- **Quick fixes on a broken `$ref`**, with Alt+Enter on the warning, in
  JSON and YAML, for OpenAPI 3.x and Swagger 2.0:
  - *Change to '#/components/schemas/Pet'*, when the ref uses the other
    version's path (`#/definitions/Pet`) and the schema is where this
    version keeps it. A second action changes every such ref in the file.
  - *Create 'Pet' in components/schemas*, when a ref into the same file
    names a component the spec doesn't have. The new component goes after
    the last one of its section, in the file's own layout, with the least
    content that is valid for its kind.
- **Delete an unused component** from its warning, one at a time. The
  project is searched again first, so a component that got a use after
  the warning is kept.
- **No fix touches the rest of the spec.** Before a component is added or
  deleted, the result is compared with the spec as it was. If anything
  else would change, the file stays as it is and a notification says so.

### Fixed

- **Components that are in use are no longer called unused** when:
  - the ref is written with escapes: `#\/components\/schemas\/Pet`, as PHP
    writes JSON, a letter written by its code, or percent escapes in
    mixed case or on some characters only;
  - a YAML alias takes the component or a part of it;
  - the schema has an `$id` or an `$anchor` of its own to be referenced
    by;
  - the spec is outside the project, where the search for refs doesn't
    reach even the spec itself. The check no longer runs there.
- **A section that comes from somewhere else has no component called
  `$ref` or `<<`.** With `schemas: {$ref: ./schemas.yaml}`, or a YAML
  merge key in the section, that key was called an unused component.
- **A large YAML spec is checked faster.** The keys of an object are read
  once per change instead of once per `$ref`, and the refs of the project
  are collected in one pass. It shows with thousands of schemas.

## [2026.4.4]

### Changed

- **Two warnings read as one sentence.** The hint on a ref written with
  the other version's convention, and the unused-component warning, no
  longer join their two parts with a double hyphen:
  `Potentially unused component 'LegacyError': no $ref to
  #/components/responses/LegacyError found in this project`.

### Fixed

- **A number with a huge exponent in an example could run the IDE out of
  memory.** A literal such as `1e2147483647` is short to write but has two
  billion digits, and the example check wrote it out in full to report it.
  A number literal longer than 100 characters, or with an exponent beyond
  1000 either way, is no longer taken as a number, and the check says
  nothing about it. A number far from 1 is quoted in a message in
  scientific notation (`1E+31`).
- **A `$ref` resolves into a file of the other format.** A YAML spec can
  point into a JSON file and the other way round: Ctrl+Click opens the
  target, and the ref is no longer called broken. A missing file or
  fragment in the other format is still reported.
- **A remote `$ref` is left alone.** Nothing is fetched over the network,
  so an `http://`, `https://` or `//host/...` ref is no longer called
  broken, and it doesn't count towards the rating prompt.
- **Without a license, one notice instead of one per `$ref`.** Every
  `$ref` used to get its own "license required" mark. Now a single
  notification per IDE session says a license is needed, and it never
  shows while the IDE is still checking the license at startup.
- **A huge string can't make a huge message.** Every value the example
  check quotes (an enum or const value, a required property, a property
  name in the path) is cut to 40 characters, as format values already
  were, and a long list of missing required properties shows the first
  five.
- **A deeply nested example can't overflow the stack.** The example check
  reads a value up to 63 levels below the root of a spec, and leaves
  anything deeper unchecked instead of failing.
- **A `$ref` can't reach a file outside the project.** Ctrl+Click and the
  example check used to open any file a ref named: `../` out of the
  project, an absolute path or a `file://` URI. Now only a relative path
  to a file of the project resolves, in any spelling (`%2E%2E/` too), so
  a spec cloned from somewhere else can't show values from a file
  outside it. A spec opened on its own can use the files below its own
  folder.
- **A percent escape that isn't UTF-8 leaves the ref unresolved.** `%FF`
  used to become a replacement character. The example check now also
  decodes a file name, so `my%20schema.yaml` is checked as it navigates.
- **A `$ref` with lower-case escapes counts as a use.** `%7b` and `%7B`
  are the same character, so a component referenced as
  `#/components/schemas/%7bId%7d` is no longer called unused.
- **A large spec is read once per edit, not once per `$ref`.** The spec
  version used to be detected again, over the whole text, for every
  `$ref` in the file. It's now remembered until the file changes.
- **YAML headers are read as YAML reads them.** `openapi:3.0.0`, with no
  space after the colon, is one plain value in YAML and no longer makes
  a file a spec. A YAML spec written in flow style
  (`{openapi: 3.0.0, ...}`) is now recognized.

## [2026.4.3]

### Changed

- New plugin icon, in light and dark versions.

### Fixed

- The rating prompt now really deletes the list of file paths and lines that
  versions up to 2026.4.0 kept in the IDE's local settings. 2026.4.1 and
  2026.4.2 said they deleted it, but the call they used doesn't remove a
  list, so it stayed on disk. It never left your machine.
- Findings reported at the same moment from several editors are each counted
  once, and the rating prompt still shows only once.
- After 500 counted findings the counter stops tracking instead of relying
  on a reset, so the rating prompt can't come back.
- Ctrl+Click on a `$ref` written inside a split-out fragment file navigates
  when a spec points at that fragment, directly or through other fragments.
  It used to work only in files with an `openapi:` or `swagger:` header.
- A `+` in a `$ref` pointer stays a plus sign instead of becoming a space.
- A percent-encoded file name in a `$ref` (`shared%20models.yaml`) is found.
- A malformed `%` sequence in a `$ref` is shown as unresolved instead of
  being read as plain text.
- A JSON file is recognized as a spec only when `openapi` or `swagger` is a
  member of its root object. A JSON file that merely contains such a member
  deeper inside (a tool configuration, for example) is no longer treated as
  a spec. A YAML spec whose header key is quoted (`"openapi": 3.1.0`) is now
  recognized.

## [2026.4.2]

### Added

- Errors in this plugin can reach its author through the IDE's standard error
  reporter for JetBrains Marketplace, only when you send them. `PRIVACY.md`
  describes what such a report carries; the plugin itself still sends nothing.

## [2026.4.1]

### Changed

- New plugin description: a short list of what the plugin does and its
  current limits. The description and the README no longer state a trial
  length; the plugin's Marketplace page shows the current one.
- The rating prompt's local counter keeps one-way fingerprints of findings
  instead of their file paths, and deletes the list that earlier versions
  kept.
- `PRIVACY.md` describes the values the plugin keeps in the IDE's local
  settings.

## [2026.4.0]

### Added

- **OpenAPI 3.2 support in the example check.** OAS 3.2.0 (September 2025) is
  not yet understood by the IDE's own OpenAPI support, so a 3.2 document now
  gets its new places checked: an Example Object's `dataValue` is validated
  like `value` (`serializedValue` is wire text and is never checked), the
  schemas of `components.mediaTypes` and of a media type's `itemSchema` are
  walked, and so are operations under the new `query` method and under
  `additionalOperations`. An unreferenced `components.mediaTypes` entry is
  reported by the unused-component check like any other component. Only a
  document that declares `openapi: 3.2.x` or later gets these.
- **`format` is now checked in `example` and `default` values**, for the
  formats whose validity is unambiguous: `date-time` (RFC 3339, with an
  offset), `date`, `time`, `email`, `uuid`, `uri` (needs a scheme), `ipv4`,
  `ipv6`, `hostname`, `byte` (base64), and the `int32`/`int64` ranges. A format
  outside that list (custom, `binary`, `password`, `float`, `double`,
  `uri-reference`, ...) is never reported. `pattern` is still not checked.

### Fixed

- Review/star CTA now links to this plugin's own Marketplace
  reviews page instead of the vendor's generic plugin list.

## [2026.3.1]

### Added

- Inline `example` and `default` values are now checked against the
  schema they illustrate: a wrong type, a value outside the `enum` (or
  not the OAS 3.1 `const`), a missing required property, a wrong-typed
  property or array item, or a number/string outside its
  `minimum`/`maximum`/`minLength`/`maxLength` gets a warning on the exact
  offending value. Covers schema examples and defaults at any depth
  (plus OAS 3.1 `examples` arrays), parameter and header examples, and
  JSON request/response body examples, in OAS 3.0, OAS 3.1 and Swagger
  2.0. It's the same kind of check as Spectral's
  `oas3-valid-schema-example`/`oas3-valid-media-example` and Redocly's
  `no-invalid-schema-examples`/`no-invalid-media-type-examples`, with no
  CLI or account.
- OAS 3.1 type arrays (`type: [string, "null"]`), OAS 3.0 `nullable` and
  Swagger 2.0 `x-nullable` are understood, and `$ref`s are followed
  through local files in either format.
- Fail-closed by design: schemas using `allOf`/`oneOf`/`anyOf`/`not`/`if`,
  remote `$ref`s, unquoted YAML values that YAML 1.1 and 1.2 parsers read
  differently (`2024-01-01`, `yes`, `010`), `readOnly`/`writeOnly`
  required properties and non-JSON media types are skipped, never
  guessed at.

## [2026.3.0]

### Added

- Reusable components that nothing in the project references are now
  shown grayed out as "potentially unused": schemas, responses,
  parameters, examples, request bodies, headers, links and callbacks
  under `components`, or Swagger 2.0 `definitions`. Same check as
  Spectral's `oas3-unused-component`/`oas2-unused-definition` and
  Redocly's `no-unused-components`, with no CLI or account. References
  are found across every YAML and JSON file in the project, including
  split-out fragment files and files in the other format.
  `securitySchemes` (used by name, never by `$ref`) and schemas used
  only through a `discriminator` mapping or as implicit discriminator
  subtypes are never reported.

### Fixed

- The plugin description listed "OAS 3.1 type-union validation", which
  this plugin doesn't do. Removed from the description; it will only be
  listed again once it actually ships.
- A stray comma in the 2026.1.3 changelog entry.

## [2026.2.0]

### Added

- An unresolved `$ref` written with the *other* OAS version's
  schema-location convention (Swagger 2.0's `#/definitions/...` used
  inside an OpenAPI 3.x document, or vice versa) now gets a specific
  explanation instead of a generic "cannot resolve reference". It's the
  single most common real mistake left behind by a spec migration.

## [2026.1.3]

### Added

- Review/star CTA: after 10 distinct real unresolved `$ref` findings, a
  one-time notification asks whether to rate the plugin on Marketplace,
  with a permanent "Don't ask again" option. The "license required"
  message never counts towards this; only a genuinely broken
  reference does. Standard mechanism used catalog-wide since
  2026-08-24, rolled out to this plugin now.

## [2026.1.2]

### Fixed

- Ctrl+Click/Ctrl+B on a `$ref` value showed "No usages found" instead
  of navigating, in every real IDE session (even with a trial license
  active). Live logging confirmed that the bundled-handler
  suppressor and this plugin's own reference resolution both worked
  correctly in isolation, but the platform never fell back to the
  generic reference after suppressing the bundled handler. Fixed by
  registering a real `GotoDeclarationHandler` (the same extension
  point the bundled handler itself uses), sidestepping that broken
  hand-off entirely. Same root cause and fix as asyncapi-companion
  0.1.1, ported here once confirmed working there first.

## [2026.1.1]

### Fixed

- Removed an internal Marketplace product code that had been
  mistakenly documented in this changelog. No user-facing change.

## [2026.1.0]

### Changed

- **Version scheme**: this plugin now versions as `YYYY.MINOR.PATCH`
  (JetBrains's own convention for Paid/Freemium plugins) instead of
  semver (`0.1.x`), as required by the same hard Marketplace validation
  rule already hit once with `ansible-companion`: `<product-descriptor>`'s
  `release-version` must share its leading digits with the plugin's own
  version.

### Added

- `<product-descriptor>` in `plugin.xml`, with the real product code
  JetBrains Marketplace assigned on enrolling this plugin in the Paid
  pricing model. No `optional="true"`: unlike every Freemium plugin
  in this catalog, this is 100% Paid, no free tier, so the base plugin
  itself requires a license.

## [0.1.0]

### Added

- Go-to-definition (Ctrl+Click) for `$ref` values in OpenAPI/Swagger
  specs, resolved entirely against local files, with no HTTP client
  anywhere in this plugin. Works for both JSON and YAML specs, same-file
  and cross-file references.
- Broken `$ref` values (pointing at a document/pointer that doesn't
  exist) are flagged with a warning.
- Specs detected by real content (`openapi: "3.x"` / `swagger: "2.0"`
  top-level key), never by file extension.
- 100% Paid, no free tier: every feature above requires a license.

### Known gaps (v1 scope cuts, tracked for a future release)

- Cross-format resolution (JSON `$ref` into a YAML file, or vice versa)
  isn't supported yet: same-format only.
- No OAS-version-aware `$ref` convention validation yet.
- No full JSON Schema instance validation (OAS 3.1 type unions
  included), a meaningfully larger scope than reference resolution.

[Unreleased]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.5.0...HEAD
[2026.5.0]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.4.4...2026.5.0
[2026.4.4]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.4.3...2026.4.4
[2026.4.3]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.4.2...2026.4.3
[2026.4.2]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.4.1...2026.4.2
[2026.4.1]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.4.0...2026.4.1
[2026.4.0]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.3.1...2026.4.0
[2026.3.1]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.3.0...2026.3.1
[2026.3.0]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.2.0...2026.3.0
[2026.2.0]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.1.3...2026.2.0
[2026.1.3]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.1.2...2026.1.3
[2026.1.2]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.1.1...2026.1.2
[2026.1.1]: https://github.com/GapHunterLabs/openapi-companion/compare/2026.1.0...2026.1.1
[2026.1.0]: https://github.com/GapHunterLabs/openapi-companion/compare/0.1.0...2026.1.0
[0.1.0]: https://github.com/GapHunterLabs/openapi-companion/commits/0.1.0
