// Stub minimo de Arduino para ejecutar firmware_avanzado.ino en una PC (g++).
// Solo para pruebas automaticas de la logica; no simula la electrica real.
#pragma once
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <deque>
#include <algorithm>

typedef uint8_t byte;
#define F(s) (reinterpret_cast<const __FlashStringHelper *>(s))
class __FlashStringHelper;
#define HIGH 1
#define LOW 0
#define OUTPUT 1
#define INPUT 0
#define A0 14
#define A1 15
#define A2 16
#define A3 17
#define F_CPU 16000000UL

extern unsigned long g_us;      // tiempo simulado en microsegundos
inline unsigned long millis() { return g_us / 1000; }
inline unsigned long micros() { return g_us; }
inline void delayMicroseconds(unsigned int us) { g_us += us; }
inline void noInterrupts() {}
inline void interrupts() {}
template <class T, class L, class H> T constrain(T x, L a, H b) { return x < a ? a : (x > b ? b : x); }

extern uint8_t g_port[24];
extern int g_pinLevel[24];
inline void pinMode(uint8_t, uint8_t) {}
inline void digitalWrite(uint8_t p, uint8_t v) { g_pinLevel[p] = v; if (v) g_port[p] = 1; else g_port[p] = 0; }
inline volatile uint8_t *portOutputRegister(uint8_t port) { return &g_port[port]; }
inline uint8_t digitalPinToPort(uint8_t pin) { return pin; }   // un "puerto" por pin
inline uint8_t digitalPinToBitMask(uint8_t) { return 1; }

extern int g_distDel, g_distTras;   // cm, -1 = sin eco
inline unsigned long pulseInLong(uint8_t pin, uint8_t, unsigned long timeout) {
  int d = (pin == 5) ? g_distDel : g_distTras;
  if (d < 0) { g_us += timeout; return 0; }
  unsigned long dur = (unsigned long)d * 58 + 29;
  if (dur > timeout) { g_us += timeout; return 0; }
  g_us += dur + 400;
  return dur;
}

struct FakeSerial {
  std::deque<char> in;
  std::string out;
  void begin(long) {}
  int available() { return (int)in.size(); }
  int read() { if (in.empty()) return -1; char c = in.front(); in.pop_front(); return (uint8_t)c; }
  void print(const char *s) { out += s; }
  void print(char c) { out += c; }
  void print(int v) { out += std::to_string(v); }
  void print(const __FlashStringHelper *s) { out += reinterpret_cast<const char *>(s); }
  template <class T> void println(T v) { print(v); out += "\r\n"; }
  void println() { out += "\r\n"; }
  void feed(const std::string &s) { for (char c : s) in.push_back(c); }
};
extern FakeSerial Serial;
class SoftwareSerial : public FakeSerial {
 public:
  SoftwareSerial(int, int) {}
};
