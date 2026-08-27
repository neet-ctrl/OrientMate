---
name: Android monitor lifecycle
description: Reliability constraints for the native orientation-monitor service.
---

The orientation monitor should prefer one foreground service with a simple lifecycle, a continuously scheduled detection loop, and fully cancellable overlay animations. Avoid adding a separate service process, alarm-driven restarts, task-removal restarts, and periodic listener toggling as a combined “reliability” layer without device testing.

**Why:** The combined restart/process layer caused the service and bubble to become unreliable after a few detections, while tapping the notification appeared to recover it.

**How to apply:** Make small, independently verifiable lifecycle changes; keep animation ownership explicit; do not claim multi-day reliability without testing on the target Android device.