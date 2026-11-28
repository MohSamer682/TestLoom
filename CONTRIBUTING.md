# Contributing

Thanks for taking a look. Bug reports and small, focused pull requests are the most useful.

## Before you start

Open an issue first for anything bigger than a bug fix, so we can agree on the approach before you write code.

## Making a change

1. Branch from `main`: `feature/<name>`, `fix/<name>`, `docs/<name>` or `chore/<name>`.
2. Keep the change to one concern. If you touch the ISTQB rules in `core`, add a test that fails without your change.
3. Run the checks:

   ```bash
   cd backend && mvn clean verify
   cd frontend && npm test && npm run build
   ```

4. If you change colours, run `python3 frontend/dev/check-contrast.py frontend/src/styles/tokens.css`. Every pair must pass in light and dark.
5. Schema changes go in a new Flyway migration. Never edit one that has been merged.

## Commits and pull requests

Commits follow [Conventional Commits](https://www.conventionalcommits.org/): `type(scope): summary`, imperative, lowercase, under 72 characters. Use the body to say why.

Fill in the pull request template. Add screenshots, light and dark, for any visible UI change.

## Reporting a security problem

Please don't open a public issue. Email the maintainer listed on the GitHub profile instead.
