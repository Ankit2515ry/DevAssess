# Runbook: AI tutor errors

- **Symptoms:** Candidates see *"The tutor did not answer. Perhaps its model is not running."* or `rj_ai_requests_total{outcome="failed"}` rises.
- **Impact:** Tutor chat is unavailable; editing, terminals, visible tests, and submissions continue normally.
- **Automatic:** Failed questions do not count against the candidate's 30-question session quota.
- **Diagnose:**
  1. Check Ollama: `dev/ollama.sh status`.
  2. Check `ai-assistant-service`: `dev/services.sh status` and `tail -n 50 dev/.run/ai-assistant-service.log`.
- **Fix:** Start Ollama (`dev/ollama.sh start`) and/or `ai-assistant-service` (`dev/services.sh start tutor`). If GPU memory is tight, wait 10 minutes or restart Ollama to unload the model.
- **Afterwards:** Ask one test question (`dev/ollama.sh ask "ping"`) and confirm `rj_ai_requests_total{outcome="answered"}` increments.
