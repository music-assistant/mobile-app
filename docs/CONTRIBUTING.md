# Contributing

## Contributing translations

You can help translate the app by [joining the Lokalise project](https://app.lokalise.com/public/695520566a0e9085a45b61.13739013/).

## Contributing code

The project is in an early stage of development. Any help (especially from designers and iOS developers) is appreciated. To contribute:

1. [Set up your development environment](DEV-ENVIRONMENT.md)
2. [Find an issue](https://github.com/music-assistant/mobile-app/issues) to work on - if you've noticed something wrong or missing, please file an issue about it before creating a PR so it can be discussed
3. Ask in the issue if you can work on it - this prevents multiple people from working on an issue at the same time and makes sure that a PR won't be rejected because the change is undesired
4. Submit a PR with "Closes #<issue number>" at the top of the description - PRs without an issue (or by a user not assigned to an issue) will be closed

## Git workflow

- PRs should be merged to `main`
- When a release is made, the commit used should be tagged with the release version using the format `android-<version name>` and `ios-<version name>` for Android and iOS releases respectively.
- If a hotfix needs to be made to a previous stable release, a new branch should be created from the stable release tag and PRs should be merged to that. Once the hotfix is released, these changes will need to be merged to `main`.

## AI Policy
This project follows the [OHF AI Policy](https://github.com/music-assistant/.github/blob/main/AI_POLICY.md). Please read it before submitting AI-assisted contributions. The TLDR: AI tools are allowed, but a human is responsible and must review and understand every change. Autonomous agents and unreviewed AI output will be rejected.

## Code guidelines

### Translations

- Edit only the English file, `composeResources/values/strings.xml`. Lokalise syncs the `values-*` locale files.
- Do not edit a `values-*` file. If you remove a key from the English file, Lokalise removes it from the locale files.
- To change a string, add a new key and remove the old key. Translators see a new key, but they do not see a changed text.
