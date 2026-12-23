## 1. Replay

- [x] 1.1 `ApplyDiskStateTest` replays every preset project per preset release and `no-schema` per release through `diskState`: state, total and complete where the CLI answered, no state where it didn't
- [x] 1.2 The unreplayable projects are named with their reason, and a recorded difference that starts agreeing fails the test
- [x] 1.3 Floors on the number of answers and no-answers compared, so a reader that always or never answers fails
- [x] 1.4 The `lifecycle-apply` layouts on the newest release are replayed through `diskState` too: they hold the blocked answers (a tracked file with no task, a missing one, a glob that matches nothing) that no task-progress project has. A mutation dropping the zero-task blocked rule survived the first replay; this one kills it
