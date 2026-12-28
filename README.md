# OpenAPI Companion

IntelliJ-family plugin. Reliable go-to-definition (Ctrl+Click / Ctrl+B)
for `$ref` values in OpenAPI/Swagger specs written in JSON or YAML,
resolved entirely against local files, a warning on any `$ref` that
doesn't actually resolve, detection of reusable components that
nothing in the project references, and `example`/`default` values
checked against their schema.

![OpenAPI Companion: catch what's wrong in an OpenAPI spec before your API consumers do](docs/media/hero.gif)

Each feature on its own:
[Example validation](docs/media/01-example-validation.gif) ·
[Unused components](docs/media/02-unused-components.gif) ·
[$ref navigation and broken $refs](docs/media/03-refs.gif)

**100% Paid, no free tier.** Unlike every other plugin in this catalog,
this one has no permanently-free base: every feature requires a
license once the free trial ends.

## Why it exists

In an OpenAPI spec split across files, `$ref` is how paths, schemas and
responses point at each other, and resolving external references reliably
on large specs, without slowing the IDE, is the hard part. A broken `$ref`
usually surfaces only when code generation or the docs build fails. This
plugin adds Ctrl+Click / Ctrl+B go-to-definition for `$ref` values in JSON
or YAML specs, resolved entirely against local files, and warns on any
`$ref` that doesn't resolve.

## Why built this way

- **No HTTP client anywhere in this plugin.** `$ref` resolution walks
  local files only, relative to the file that holds the ref, into JSON
  or YAML files alike. A remote ref (`http://`, `https://`,
  `//host/...`) is never fetched: it has no navigation and gets no
  warning.
- **Refs stay inside the project.** A ref that climbs out of the project
  with `../`, an absolute path or a `file://` URI doesn't resolve, so a
  spec cloned from somewhere else can't open or quote a file outside
  it. A spec opened on its own, outside any project, can use the files
  below its own folder.
- **Two independent PSI backends, not one lenient parser.** OpenAPI
  specs are written in JSON and YAML close to interchangeably in
  practice, so this plugin resolves `$ref` natively against both
  (`com.intellij.json.psi` and `org.jetbrains.yaml.psi`) rather than
  favoring one format and leaving the other half-supported.
- **Detected by real content, never by file extension** (`openapi:
  "3.x"` / `swagger: "2.0"` at the top level, in YAML block or flow
  style or in JSON). A `.json`/`.yaml` file
  alone means nothing, same principle already established elsewhere in
  this catalog.
- Every rule here is a normal `Annotator`/`PsiReferenceContributor`,
  which the platform's own background daemon already schedules off the
  UI thread, so resolving references never freezes the IDE.

## Usage

Open a JSON or YAML file with a top-level `openapi: "3.x"` or `swagger:
"2.0"` field. Ctrl+Click (or Ctrl+B) any `$ref` value: same-file
pointers and cross-file references both navigate to the real
definition. A `$ref` that doesn't resolve is flagged with a warning.

The same works inside split-out fragment files (no top-level `openapi:`
key) once a spec points at them, directly or through other fragments up
to 8 files away. A YAML or JSON file that no spec uses, such as a
standalone JSON Schema, is left to the IDE. Percent-encoded characters
in a `$ref` are decoded (`%20` is a space, `+` stays a plus sign), and
a malformed `%` sequence, or one whose bytes aren't UTF-8 (`%FF`), is
reported as unresolved.

### Potentially unused components

A reusable component that no `$ref` anywhere in the project points to
is shown grayed out, like any unused declaration in the IDE: a schema,
response, parameter, example, request body, header, link or callback
under `components`, or a Swagger 2.0 `definitions` entry. It's the same
check as Spectral's `oas3-unused-component` / `oas2-unused-definition`
and Redocly's `no-unused-components`, but with no Spectral CLI to
install and no account.

References are looked up in every YAML and JSON file in the project,
not only in files recognized as specs: split-out fragment files (no
top-level `openapi:` key) and files in the other format both count.
Never reported, by design:

- `securitySchemes`: they're used by name in `security`, never
  through `$ref`.
- A schema named in a `discriminator` mapping, or an implicit
  discriminator subtype (a schema whose `allOf` points at a schema that
  declares a `discriminator`), the false-positive trap other tools
  have fallen into.

Known limitations, all in the direction of fewer warnings rather than
wrong ones: two files declaring a component with the same name share
their references (a use of one counts for both); a reference from
another repository can't be seen, hence "potentially"; and there's no
automatic removal, since deleting a component a consumer elsewhere
still needs isn't reversible. Settings -> Editor -> Inspections ->
OpenAPI Companion turns it off or changes its severity.

### Example and default values checked against their schema

An inline `example` or `default` that contradicts the schema it
illustrates gets a warning, pointing at the exact offending value:

- a schema's own `example`/`default` at any depth (and, in OAS 3.1, its
  `examples` array);
- a parameter's or header's `example`/`examples`;
- a JSON media type's `example`/`examples` (request and response bodies);
- Swagger 2.0 parameter/header `default`s and JSON response `examples`;
- **OpenAPI 3.2** documents also get their new places checked: an Example
  Object's `dataValue` (validated like `value`; `serializedValue` is wire
  text and never checked), the schemas of `components.mediaTypes` and of a
  media type's `itemSchema`, operations under the `query` method and under
  `additionalOperations`. A `components.mediaTypes` entry that nothing
  references is reported by the unused-component check like any other
  component. Only a document that declares `openapi: 3.2.x` (or later) gets
  these.

Checked: `type` (OAS 3.1 type arrays such as `[string, "null"]`, OAS 3.0
`nullable`, Swagger 2.0 `x-nullable`), `enum`, `const` (OAS 3.1),
`required`, `properties`, `items`, `minimum`/`maximum` (both the boolean
and the numeric `exclusiveMinimum`/`exclusiveMaximum`),
`minLength`/`maxLength`, and `format` for the formats whose validity is
unambiguous: `date-time` (RFC 3339, offset required), `date`, `time`,
`email`, `uuid`, `uri` (needs a scheme), `ipv4`, `ipv6`, `hostname`, `byte`
(base64), and the `int32`/`int64` ranges. `$ref`s are followed through the project's files in
either format, by the same rule as Ctrl+Click, so a YAML spec whose schema lives in a JSON file is checked
too. Same kind of check as Spectral's `oas3-valid-schema-example` /
`oas3-valid-media-example` and Redocly's `no-invalid-schema-examples` /
`no-invalid-media-type-examples`, with no CLI and no account.

It's fail-closed: anything it can't decide for certain is skipped, never
reported. Deliberately skipped:

- schemas using `allOf`, `oneOf`, `anyOf`, `not` or `if`/`then`/`else`,
  and `$ref`s that don't resolve to a file in the project (remote refs
  are never fetched);
- unquoted YAML values that YAML 1.1 and YAML 1.2 parsers read
  differently (`2024-01-01`, a timestamp in 1.1; `yes`, a boolean in
  1.1; `010`, octal in 1.1; `12:30`), since different tools in the same
  pipeline would disagree on their type;
- a missing required property that is `readOnly` or `writeOnly`, which an
  example can legitimately leave out depending on its direction;
- non-JSON media types (an XML or plain-text example is a string by
  design), `externalValue`, and a top-level `example: null`;
- Swagger 2.0 `x-example`, a vendor extension some tools read as raw
  field text.

`pattern` isn't checked yet, and a `format` outside the list above
(custom formats, `binary`, `password`, `float`, `double`, `uri-reference`,
...) is never reported.

## v1 scope cuts (documented, not silent)

- No broad OAS-version-aware validation yet, but the single most common
  real mistake in that space is caught: a `$ref` written with the
  *other* version's schema-location convention (Swagger 2.0's
  `#/definitions/...` used inside an OpenAPI 3.x document, or vice
  versa) gets a specific explanation instead of a generic "cannot
  resolve". Most real spec migrations leave a few of these behind.
- Not a full JSON Schema validator: `example`/`default` values are checked
  against the keywords listed above (OAS 3.1 type unions included), and
  anything else is skipped rather than guessed.

## Buying for a team

Pro licenses, for one developer or a whole team, are sold only through
JetBrains Marketplace: open the [Pricing tab](https://plugins.jetbrains.com/plugin/33349-openapi-companion/pricing) on the plugin's
page. JetBrains Marketplace handles checkout and license management.

## Support

- **Bugs and feature requests:** [GitHub Issues](https://github.com/GapHunterLabs/openapi-companion/issues)
- **Questions, or custom rules for a team's codebase:** **contact@gaphunterlabs.com**
- **Security vulnerabilities:** report privately as described in [SECURITY.md](SECURITY.md), not in a public issue.
- **Privacy and network behavior:** [PRIVACY.md](PRIVACY.md)

## Development

```
./gradlew test           # unit tests
./gradlew buildPlugin    # generates build/distributions/*.zip
./gradlew verifyPlugin   # checks compatibility against real IDEs
```

## License

The source code is licensed under the Apache License 2.0. See `LICENSE`.

The plugin published on JetBrains Marketplace is distributed under the [Gap Hunter Labs End User License Agreement](https://gaphunterlabs.github.io/eula/) ([Spanish](https://gaphunterlabs.github.io/es/eula/)). The EULA covers the paid license for the plugin (bought on JetBrains Marketplace), warranty, liability, and support. It does not restrict any right the Apache License gives you over the source code.
