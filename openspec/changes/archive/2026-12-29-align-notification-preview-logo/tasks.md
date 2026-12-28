# Tasks

## 1. One flame for the notifications and their preview

- [x] 1.1 Move `ic_notification.xml` unchanged from `android/app/src/main/res/drawable/` to
  `android/ui/src/main/res/drawable/`, and have `CookNotifications`, `MonitorService` and
  `MonitorServiceTest` name it from `:ui`'s resources — verify: `MonitorServiceTest` passes, the
  app builds, and lint passes on both modules
- [x] 1.2 Draw the flame in `NotificationPreview`'s header, read from that drawable and tinted in
  the theme's accent, in place of Lucide's thermometer; `Icon`'s KDoc no longer says every icon is
  a Lucide one — verify: `:ui` compiles and its lint passes

## 2. Reference images

- [x] 2.1 Record `NotificationScreenshotTest`'s 36 reference images in a linux/amd64 container
  like CI's, then run `verifyRoborazziDebug` in it over every reference — verify: `git status`
  lists only the 36 `notification-*` images as changed, each showing the flame in its header,
  and the verification passes
- [x] 2.2 Say in `docs/ROADMAP.md`'s logo entry that the notification preview carries the flame
  too — verify: `just repository-check` passes on its Markdown and links

## 3. Integration

- [x] 3.1 `just check` passes — verify: `just check` locally; CI gate green on the pull request

## Workflow follow-up

- The stage 3 exit check is a real cook, a field check: it stays in `docs/ROADMAP.md`'s pending
  checks and does not hold back this change.
- Archive the change in the pull request that does its last task.
