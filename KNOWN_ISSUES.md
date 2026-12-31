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

## A `$ref` in a very large file isn't seen by the unused-component check

The IDE doesn't index the text of a file over 2.5 MB (its default limit), so a component whose only ref is in such a
file is shown as potentially unused. "Delete unused component" reads the YAML and JSON files of the project from 1 MB
to 20 MB before it deletes anything, so it keeps that component. A file over 20 MB isn't read.

Meanwhile: check by hand before deleting a component if the project has a YAML or JSON file over 20 MB.

## Not tested yet

- A ref into a folder the IDE excludes from the project (for example a folder marked Excluded). The plugin
  resolves only into project content, so I expect such a ref to be reported as unresolved, but no test covers it.
- A ref that goes through a symbolic link.
