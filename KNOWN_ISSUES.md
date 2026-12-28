# Known issues: OpenAPI Companion

These are the open issues I know about in the current version: what happens, and what you can do meanwhile. The
limits that are part of the design, such as remote refs never being fetched, are in the README under
[Known limitations](README.md#known-limitations). If you hit something that isn't here, please open a
[GitHub issue](https://github.com/GapHunterLabs/openapi-companion/issues).

## A `$ref` with an absolute path doesn't resolve

A ref resolves only by a path relative to the file that holds it. An absolute path (`/specs/pet.yaml`,
`C:/specs/pet.yaml`) or a `file://` URI is refused before the file is looked up, even when it points inside the
project, so the ref gets the "Cannot resolve reference" warning.

Meanwhile: write the ref relative to the file that holds it, for example `../schemas/pet.yaml`.

## A `$ref` with mixed-case or partial percent escapes doesn't count as a use

The unused-component check looks for each component's pointer as written, fully percent-encoded with upper-case
hex digits, and fully encoded with lower-case ones. A ref that mixes the two cases (`%7b...%7D`), or encodes only
some of the characters of the pointer, isn't found, so the component it points to can be shown as potentially
unused. Navigation and the broken-ref warning aren't affected: they decode the ref first.

Meanwhile: write the escapes of one ref in a single case.

## Not tested yet

- A ref into a folder the IDE excludes from the project (for example a folder marked Excluded). The plugin
  resolves only into project content, so I expect such a ref to be reported as unresolved, but no test covers it.
- A ref that goes through a symbolic link.
