## Summary

<!-- What changes and why. The main changes as a list, by file or directory -->

## Related issues and pull requests

<!-- Optional. Closes #number, related issues and pull requests, merge order, and expected conflicts. Delete the section if there are none -->

## Verification

<!-- The commands you ran and their results, with the runtime version for measurements. For example: npm run lint, hugo --source site, sh tools/java/ci.sh, or a dsdos test command and its result -->

-

## Checklist

<!-- Delete the items that don't apply -->

- [ ] Only techniques that the first hard rule in `AGENTS.md` allows, each statement citing public sources, and the card where no source describes the technique directly
- [ ] Content added to docs/ verified with `dsdos test` or a lab
- [ ] `npm run lint` passes, and the changed text follows the rules textlint can't check (the rules in style/, reviewed as style/review/README.md describes)
- [ ] For a change to an English document, the Japanese translation updated with its `source-commit`, or the contradicting translation removed
- [ ] No generated payloads committed
