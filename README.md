# OpenAPI Companion

Catch what's wrong in an OpenAPI spec before your API consumers do. OpenAPI Companion is a plugin for
IntelliJ-based IDEs (2024.3 or later) that works on OpenAPI 3.x and Swagger 2.0 specs written in JSON or YAML:

- **Go to definition on `$ref`** (Ctrl+Click or Ctrl+B), in the same file or in another file of the project, JSON
  or YAML, including split-out fragment files.
- **Broken `$ref` warnings**, with a specific explanation when a ref uses the other version's convention
  (`#/definitions/` in OpenAPI 3.x, `#/components/` in Swagger 2.0).
- **Quick fixes**: change a ref to this version's path, one or all of the file; create the component a ref is
  missing; delete a component nothing uses.
- **Unused components**: schemas, responses, parameters and the rest of `components` (or Swagger 2.0
  `definitions`) that nothing in the project references are grayed out, like unused code.
- **Examples checked against their schema**: an `example` or `default` that contradicts the schema it
  illustrates gets a warning on the exact offending value, including OpenAPI 3.1 type unions and OpenAPI 3.2
  documents.

Everything is resolved against the files of your project. The plugin has no HTTP client and makes no network
calls: no account and no CLI to install. The only thing that can leave your machine is an error report you choose
to send through the IDE (see [PRIVACY.md](PRIVACY.md)).

![OpenAPI Companion: catch what's wrong in an OpenAPI spec before your API consumers do](docs/media/hero.gif)

Each feature on its own:
[Example validation](docs/media/01-example-validation.gif) ·
[Unused components](docs/media/02-unused-components.gif) ·
[Broken $refs](docs/media/03-refs.gif) ·
[$ref paths from Swagger 2.0](docs/media/04-ref-paths.gif) ·
[$ref navigation](docs/media/05-ref-navigation.gif)

**Paid plugin with a free trial.** Every feature is included in the trial and in the license. Prices for
one developer or a team are on the [Pricing tab](https://plugins.jetbrains.com/plugin/33349-openapi-companion/pricing).

## Why I built it

In an OpenAPI spec split across files, `$ref` is how paths, schemas and responses point at each other. A broken
`$ref` or an example that no longer matches its schema usually surfaces late, when code generation, the docs
build or an API consumer fails. I wanted those mistakes to show up in the editor, while the spec is being
written, without installing a linter CLI or sending the spec to a service.

## Usage

Open a JSON or YAML file with a top-level `openapi: 3.x` or `swagger: "2.0"` field, in YAML block or flow style or
in JSON. The spec is recognized by its content, never by its file name.

- Ctrl+Click (or Ctrl+B) any `$ref` value: same-file pointers and references to other files of the project open
  the real definition, whichever of the two formats each file uses. A `$ref` that doesn't resolve gets a warning.
- The same works inside fragment files (no top-level `openapi:` key) once a spec points at them, directly or
  through other fragments, up to 8 files away. A YAML or JSON file that no spec uses, such as a standalone JSON
  Schema, is left to the IDE.
- Percent-encoded characters in a `$ref` are decoded (`%20` is a space, `+` stays a plus sign). A malformed `%`
  sequence, or one whose bytes aren't UTF-8 (`%FF`), leaves the ref unresolved.
- A ref resolves only to a file inside the project, by a relative path. A ref that climbs out of the project
  with `../`, an absolute path or a `file://` URI doesn't resolve, so a spec cloned from somewhere else can't open
  or quote a file outside it. A spec opened on its own, outside any project, can use the files below its own
  folder.

### Quick fixes

Alt+Enter on a warning:

- **Change to '#/components/schemas/Pet'**: for a ref that uses the other version's path, such as
  `#/definitions/Pet` in an OpenAPI 3.x spec. A second action changes every such ref in the file, for a spec that
  was migrated by hand.
- **Create 'Pet' in components/schemas**: for a ref into the same file whose component doesn't exist. It adds the
  least content that is valid for its kind (`type: object` for a schema, a `description: TODO` for a response) and
  puts the caret there. It works for schemas, responses, parameters, examples, request bodies, headers, links and
  callbacks, and for Swagger 2.0 `definitions`, `parameters` and `responses`.
- **Delete unused component 'Pet'**: searches the project again and deletes the component only if it still has no
  use. It works on one component at a time, because a use from another repository can't be seen. A comment above the
  component stays.

The first is offered only when the new path resolves, and the second only when this file is where the component
belongs: not when its section comes from another file or from a YAML alias. Before a component is added or deleted, the
result is compared with the spec as it was. If something else would change, or the file has a syntax error, it stays as
it is and a notification says so. Each fix is one undo step, and the file keeps its layout.

### Unused components

A reusable component that no `$ref` in the project points to is shown grayed out: a schema, response, parameter,
example, request body, header, link or callback under `components` (and `components.mediaTypes` in OpenAPI 3.2),
or a Swagger 2.0 `definitions` entry. It's the same kind of check as Spectral's `oas3-unused-component` /
`oas2-unused-definition` and Redocly's `no-unused-components`, run inside the IDE.

References are looked up in every YAML and JSON file in the project, including fragment files and files in the
other format. Never reported, by design:

- `securitySchemes`, which are used by name in `security`, never through `$ref`;
- a schema named in a `discriminator` mapping, or an implicit discriminator subtype (a schema whose `allOf`
  points at a schema that declares a `discriminator`);
- a schema with an `$id` or an `$anchor` of its own, which can be referenced by that name;
- a component that a YAML alias takes, whole or in part.

The check needs the project to search in, so it doesn't run on a spec opened from outside it.

Two files declaring a component with the same name share their references, and a reference from another
repository can't be seen, hence "potentially unused". Nothing is removed unless you ask for it. Settings > Editor >
Inspections > OpenAPI Companion turns the check off or changes its severity.

### Example and default values checked against their schema

Checked places:

- a schema's own `example`/`default` at any depth (and, in OpenAPI 3.1, its `examples` array);
- a parameter's or header's `example`/`examples`;
- a JSON media type's `example`/`examples` (request and response bodies);
- Swagger 2.0 parameter and header `default`s and JSON response `examples`;
- in OpenAPI 3.2 documents: an Example Object's `dataValue`, the schemas of `components.mediaTypes` and of a media
  type's `itemSchema`, and operations under `query` and `additionalOperations`.

Checked keywords: `type` (OpenAPI 3.1 type arrays, OpenAPI 3.0 `nullable`, Swagger 2.0 `x-nullable`), `enum`,
`const`, `required`, `properties`, `items`, `minimum`/`maximum` and both forms of
`exclusiveMinimum`/`exclusiveMaximum`, `minLength`/`maxLength`, and the formats whose validity is unambiguous:
`date-time` (RFC 3339, offset required), `date`, `time`, `email`, `uuid`, `uri`, `ipv4`, `ipv6`, `hostname`,
`byte`, and the `int32`/`int64` ranges. A `$ref` to another file of the project is followed by the same rule as
Ctrl+Click, so a YAML spec whose schema lives in a JSON file is checked too.

The check is fail-closed: anything it can't decide for certain is skipped, never reported. Skipped on purpose:
`allOf`, `oneOf`, `anyOf`, `not` and `if`/`then`/`else`; a `$ref` that doesn't resolve to a file of the project;
unquoted YAML values that YAML 1.1 and 1.2 read differently (`2024-01-01`, `yes`, `010`, `12:30`); a missing
required property that is `readOnly` or `writeOnly`; non-JSON media types, `externalValue` and a top-level
`example: null`; Swagger 2.0 `x-example`; and any value 64 or more levels below the root of the spec.
`pattern` and formats outside the list above (`binary`, `password`, `uri-reference`, custom formats) are not
checked. A value quoted in a warning is cut to 40 characters, and a long list of missing required properties
names the first five.

## Known limitations

- **A remote `$ref`** (`https://...`) is never fetched: it has no navigation and gets no warning, and the
  example check skips the schema behind it.
- **Only relative paths resolve.** An absolute path doesn't resolve, even to a file inside the project.
- This is not a full JSON Schema validator: keywords outside the list above are skipped rather than guessed.

The open issues I know about are in [KNOWN_ISSUES.md](KNOWN_ISSUES.md).

## Buying for a team

Licenses for one developer or a whole team are sold through JetBrains Marketplace, which handles checkout and
license management: see the [Pricing tab](https://plugins.jetbrains.com/plugin/33349-openapi-companion/pricing).
More about the plugin: [gaphunterlabs.com/catalog/openapi-companion](https://gaphunterlabs.com/catalog/openapi-companion/).

## Support

- **Bugs and feature requests:** [GitHub Issues](https://github.com/GapHunterLabs/openapi-companion/issues)
- **Questions, or custom rules for a team's codebase:** contact@gaphunterlabs.com
- **Security vulnerabilities:** report them privately as described in [SECURITY.md](SECURITY.md), not in a
  public issue.
- **Privacy and network behavior:** [PRIVACY.md](PRIVACY.md)

## Development

```
./gradlew test           # unit and platform tests
./gradlew buildPlugin    # builds build/distributions/*.zip
./gradlew verifyPlugin   # checks compatibility against released IDEs
```

## License

The source code is licensed under the Apache License 2.0. See `LICENSE`.

The plugin published on JetBrains Marketplace is distributed under the
[Gap Hunter Labs End User License Agreement](https://gaphunterlabs.com/eula/)
([Spanish](https://gaphunterlabs.com/es/eula/)). The EULA covers the paid license, warranty, liability and support.
It does not restrict any right the Apache License gives you over the source code.

## Support this project

If this tool saved you time, a star on GitHub helps other developers find it: https://github.com/GapHunterLabs/openapi-companion
