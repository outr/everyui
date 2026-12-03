// A fake desktop portal's ScreenCast (org.freedesktop.portal.ScreenCast), for QtCallSpec's screen shared on Wayland:
// served on a bus of the spec's own (its address the first argument), it answers as the portal does, with no dialog,
// a stream of the PipeWire node given (the second argument, on the PipeWire of the spec's own whose socket is the
// third), and hands that PipeWire to whoever asks (OpenPipeWireRemote, the socket's descriptor). It says each call on
// its standard output ("portal <member>"), for the spec to read. Built by the spec (cc, libsystemd's sd-bus): a
// fixture, never part of EveryUI.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <errno.h>
#include <unistd.h>
#include <systemd/sd-bus.h>

static const char *Desktop = "/org/freedesktop/portal/desktop";
static uint32_t node = 0;
static const char *pipewire = "";
static int sessions = 0;

static void said(const char *member) {
  printf("portal %s\n", member);
  fflush(stdout);
}

// the request's path for `token`, as the portal makes it of the caller's name
static void requestPath(sd_bus_message *m, const char *token, char *out, size_t size) {
  const char *sender = sd_bus_message_get_sender(m);
  char name[128];
  snprintf(name, sizeof(name), "%s", sender ? sender + 1 : "unknown");
  for (char *c = name; *c; c++) if (*c == '.') *c = '_';
  snprintf(out, size, "%s/request/%s/%s", Desktop, name, token);
}

// the "handle_token" (or `key`) of an a{sv} the message is at, the rest of it skipped
static int tokenOf(sd_bus_message *m, const char *key, char *out, size_t size) {
  int r = sd_bus_message_enter_container(m, 'a', "{sv}");
  if (r < 0) return r;
  out[0] = 0;
  while ((r = sd_bus_message_enter_container(m, 'e', "sv")) > 0) {
    const char *k;
    sd_bus_message_read(m, "s", &k);
    if (strcmp(k, key) == 0 && sd_bus_message_enter_container(m, 'v', "s") >= 0) {
      const char *v;
      sd_bus_message_read(m, "s", &v);
      snprintf(out, size, "%s", v);
      sd_bus_message_exit_container(m);
    } else sd_bus_message_skip(m, "v");
    sd_bus_message_exit_container(m);
  }
  return sd_bus_message_exit_container(m);
}

// Responses waiting to be sent, a moment after their requests were answered, as a portal answers once its dialog is
// done (sent at once, one could come before the caller listened for it)
static sd_bus_message *waiting[16];
static int waitingCount = 0;

// a request answered: its path returned, then its Response (0, the results `fill` writes) on it, a moment later
static int answer(sd_bus_message *m, const char *path, int (*fill)(sd_bus_message *, void *), void *data) {
  int r = sd_bus_reply_method_return(m, "o", path);
  if (r < 0) return r;
  sd_bus_message *signal = NULL;
  r = sd_bus_message_new_signal(sd_bus_message_get_bus(m), &signal, path, "org.freedesktop.portal.Request", "Response");
  if (r < 0) return r;
  // to the caller alone, as the portal sends it: the caller listens without a match rule (Chromium's does)
  sd_bus_message_set_destination(signal, sd_bus_message_get_sender(m));
  sd_bus_message_append(signal, "u", 0);
  sd_bus_message_open_container(signal, 'a', "{sv}");
  if (fill) fill(signal, data);
  sd_bus_message_close_container(signal);
  if (waitingCount < 16) waiting[waitingCount++] = signal;
  else sd_bus_message_unref(signal);
  return 1;   // (answered: 0 would have sd-bus answer again, that there is no such method)
}

static int sessionResult(sd_bus_message *s, void *data) {
  return sd_bus_message_append(s, "{sv}", "session_handle", "s", (const char *) data);
}

static int streamsResult(sd_bus_message *s, void *data) {
  (void) data;
  sd_bus_message_open_container(s, 'e', "sv");
  sd_bus_message_append(s, "s", "streams");
  sd_bus_message_open_container(s, 'v', "a(ua{sv})");
  sd_bus_message_open_container(s, 'a', "(ua{sv})");
  sd_bus_message_open_container(s, 'r', "ua{sv}");
  sd_bus_message_append(s, "u", node);
  sd_bus_message_append(s, "a{sv}", 3, "position", "(ii)", 0, 0, "size", "(ii)", 640, 480, "source_type", "u", 1);
  sd_bus_message_close_container(s);
  sd_bus_message_close_container(s);
  sd_bus_message_close_container(s);
  return sd_bus_message_close_container(s);
}

static int createSession(sd_bus_message *m, void *data, sd_bus_error *e) {
  (void) data; (void) e;
  said("CreateSession");
  char handle[128], session[128], path[256];
  tokenOf(m, "handle_token", handle, sizeof(handle));
  sd_bus_message_rewind(m, 1);
  tokenOf(m, "session_handle_token", session, sizeof(session));
  requestPath(m, handle, path, sizeof(path));
  static char sessionPath[256];
  snprintf(sessionPath, sizeof(sessionPath), "%s/session/spec/%s_%d", Desktop, session[0] ? session : "s", ++sessions);
  return answer(m, path, sessionResult, sessionPath);
}

static int selectSources(sd_bus_message *m, void *data, sd_bus_error *e) {
  (void) data; (void) e;
  said("SelectSources");
  const char *session;
  char handle[128], path[256];
  sd_bus_message_read(m, "o", &session);
  tokenOf(m, "handle_token", handle, sizeof(handle));
  requestPath(m, handle, path, sizeof(path));
  return answer(m, path, NULL, NULL);
}

static int start(sd_bus_message *m, void *data, sd_bus_error *e) {
  (void) data; (void) e;
  said("Start");
  const char *session, *parent;
  char handle[128], path[256];
  sd_bus_message_read(m, "os", &session, &parent);
  tokenOf(m, "handle_token", handle, sizeof(handle));
  requestPath(m, handle, path, sizeof(path));
  return answer(m, path, streamsResult, NULL);
}

static int openRemote(sd_bus_message *m, void *data, sd_bus_error *e) {
  (void) data;
  said("OpenPipeWireRemote");
  int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
  struct sockaddr_un a = { .sun_family = AF_UNIX };
  snprintf(a.sun_path, sizeof(a.sun_path), "%s", pipewire);
  if (fd < 0 || connect(fd, (struct sockaddr *) &a, sizeof(a)) < 0)
    return sd_bus_error_setf(e, "org.freedesktop.portal.Error.Failed", "no PipeWire at %s: %s", pipewire, strerror(errno));
  int r = sd_bus_reply_method_return(m, "h", fd);
  close(fd);
  return r;
}

// a session closed, or anything else asked of a session or a request: done
static int anything(sd_bus_message *m, void *data, sd_bus_error *e) {
  (void) data; (void) e;
  said(sd_bus_message_get_member(m));
  return sd_bus_reply_method_return(m, "");
}

static int property(sd_bus *bus, const char *path, const char *interface, const char *name, sd_bus_message *reply,
                    void *data, sd_bus_error *e);

static const sd_bus_vtable screenCast[] = {
  SD_BUS_VTABLE_START(0),
  SD_BUS_METHOD("CreateSession", "a{sv}", "o", createSession, 0),
  SD_BUS_METHOD("SelectSources", "oa{sv}", "o", selectSources, 0),
  SD_BUS_METHOD("Start", "osa{sv}", "o", start, 0),
  SD_BUS_METHOD("OpenPipeWireRemote", "oa{sv}", "h", openRemote, 0),
  SD_BUS_PROPERTY("AvailableSourceTypes", "u", property, 0, SD_BUS_VTABLE_PROPERTY_CONST),
  SD_BUS_PROPERTY("AvailableCursorModes", "u", property, 0, SD_BUS_VTABLE_PROPERTY_CONST),
  SD_BUS_PROPERTY("version", "u", property, 0, SD_BUS_VTABLE_PROPERTY_CONST),
  SD_BUS_VTABLE_END
};

static int property(sd_bus *bus, const char *path, const char *interface, const char *name, sd_bus_message *reply,
                    void *data, sd_bus_error *e) {
  (void) bus; (void) path; (void) interface; (void) data; (void) e;
  uint32_t v = strcmp(name, "AvailableSourceTypes") == 0 ? 3 : strcmp(name, "AvailableCursorModes") == 0 ? 7 : 4;
  return sd_bus_message_append(reply, "u", v);
}

static int sessionCall(sd_bus_message *m, void *data, sd_bus_error *e) {
  if (strcmp(sd_bus_message_get_interface(m) ? sd_bus_message_get_interface(m) : "", "org.freedesktop.portal.Session"))
    return 0;
  return anything(m, data, e);
}

int main(int argc, char **argv) {
  if (argc < 4) {
    fprintf(stderr, "usage: everyui-fake-screencast <bus address> <PipeWire node> <PipeWire socket>\n");
    return 2;
  }
  node = (uint32_t) strtoul(argv[2], NULL, 10);
  pipewire = argv[3];
  sd_bus *bus = NULL;
  int r = sd_bus_new(&bus);
  if (r >= 0) r = sd_bus_set_address(bus, argv[1]);
  if (r >= 0) r = sd_bus_set_bus_client(bus, 1);
  if (r >= 0) r = sd_bus_start(bus);
  if (r < 0) {
    fprintf(stderr, "no bus: %s\n", strerror(-r));
    return 1;
  }
  sd_bus_add_object_vtable(bus, NULL, Desktop, "org.freedesktop.portal.ScreenCast", screenCast, NULL);
  sd_bus_add_fallback(bus, NULL, "/org/freedesktop/portal/desktop/session", sessionCall, NULL);
  r = sd_bus_request_name(bus, "org.freedesktop.portal.Desktop", 0);
  if (r < 0) {
    fprintf(stderr, "the portal's name not had: %s\n", strerror(-r));
    return 1;
  }
  said("ready");
  for (;;) {
    r = sd_bus_process(bus, NULL);
    if (r < 0) break;
    if (r > 0) continue;
    if (waitingCount > 0) {   // (a tenth of a second after the last call, the Responses owed)
      if (sd_bus_wait(bus, 100000) == 0) {
        for (int i = 0; i < waitingCount; i++) {
          sd_bus_send(bus, waiting[i], NULL);
          sd_bus_message_unref(waiting[i]);
        }
        waitingCount = 0;
        sd_bus_flush(bus);
      }
      continue;
    }
    if (sd_bus_wait(bus, (uint64_t) -1) < 0) break;
  }
  sd_bus_unref(bus);
  return 0;
}
