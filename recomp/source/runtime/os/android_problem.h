#pragma once
#include <string>

// Why the game cannot go on, said by the app in the player's language (Cleyvin, 2026-12-21: "que no falle nada en silencio").
// `code` picks the words in GameActivity.problem (memory, files, version, xex, gpu, gpu_fatal, driver); `detail` is the exact
// cause, in English as the log has it. Waits until the player has read it. False if nobody could be told (no activity yet):
// the caller then shows its own English box.
bool TellPlayer(const char* code, const std::string& detail);
