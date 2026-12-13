// SecureKeys on the Qt backend: where the system keeps an app's wrapping keys, for the program (network/qt's
// QtKeychain and QtDpapiKeys) to keep a random key a name in, the sealing itself being done in the program. The macOS
// Keychain (a generic password item, Security.framework's SecItem calls) and Windows' DPAPI (CryptProtectData in the
// person's scope); on Linux nothing here, where the program asks the Secret Service over D-Bus itself. Nothing of Qt's.
//
// UNVERIFIED: the macOS and Windows parts are written against Apple's and the Windows SDK's headers and have not yet
// been built or run there (Voidcraft checks them on a MacBook and a Windows VM). Linux builds only the stubs.
#include "everyui.h"

#include <cstdlib>
#include <cstring>

#if defined(__APPLE__)
#include <CoreFoundation/CoreFoundation.h>
#include <Security/Security.h>
#elif defined(_WIN32)
#include <windows.h>
#include <dpapi.h>
#endif

namespace {
#if defined(__APPLE__)
CFStringRef text(const char *s) {
  return CFStringCreateWithCString(kCFAllocatorDefault, s ? s : "", kCFStringEncodingUTF8);
}

// the query for one item: its class, service and account
CFMutableDictionaryRef item(CFStringRef service, CFStringRef account) {
  CFMutableDictionaryRef q = CFDictionaryCreateMutable(kCFAllocatorDefault, 0, &kCFTypeDictionaryKeyCallBacks,
                                                       &kCFTypeDictionaryValueCallBacks);
  CFDictionarySetValue(q, kSecClass, kSecClassGenericPassword);
  CFDictionarySetValue(q, kSecAttrService, service);
  CFDictionarySetValue(q, kSecAttrAccount, account);
  return q;
}
#endif

uint8_t *copied(const void *bytes, size_t n) {
  uint8_t *out = static_cast<uint8_t *>(malloc(n > 0 ? n : 1));
  if (out != nullptr && n > 0) memcpy(out, bytes, n);
  return out;
}
}  // namespace

extern "C" {

int32_t eui_secure_store_kind(void) {
#if defined(__APPLE__)
  return 1;
#elif defined(_WIN32)
  return 2;
#else
  return 0;
#endif
}

uint8_t *eui_secure_keychain_read(const char *service, const char *account, size_t *length, int32_t *status) {
  *length = 0;
#if defined(__APPLE__)
  CFStringRef s = text(service);
  CFStringRef a = text(account);
  CFMutableDictionaryRef q = item(s, a);
  CFDictionarySetValue(q, kSecReturnData, kCFBooleanTrue);
  CFDictionarySetValue(q, kSecMatchLimit, kSecMatchLimitOne);
  CFTypeRef result = nullptr;
  OSStatus found = SecItemCopyMatching(q, &result);
  CFRelease(q);
  CFRelease(s);
  CFRelease(a);
  *status = static_cast<int32_t>(found);
  if (found != errSecSuccess || result == nullptr) return nullptr;
  CFDataRef data = static_cast<CFDataRef>(result);
  size_t n = static_cast<size_t>(CFDataGetLength(data));
  uint8_t *out = copied(CFDataGetBytePtr(data), n);
  CFRelease(result);
  *length = n;
  return out;
#else
  (void) service;
  (void) account;
  *status = -4;  // errSecUnimplemented
  return nullptr;
#endif
}

int32_t eui_secure_keychain_write(const char *service, const char *account, const char *label, const uint8_t *bytes,
                                  size_t length) {
#if defined(__APPLE__)
  CFStringRef s = text(service);
  CFStringRef a = text(account);
  CFStringRef l = text(label);
  CFDataRef data = CFDataCreate(kCFAllocatorDefault, bytes, static_cast<CFIndex>(length));
  CFMutableDictionaryRef q = item(s, a);
  CFMutableDictionaryRef change = CFDictionaryCreateMutable(kCFAllocatorDefault, 0, &kCFTypeDictionaryKeyCallBacks,
                                                            &kCFTypeDictionaryValueCallBacks);
  CFDictionarySetValue(change, kSecValueData, data);
  OSStatus status = SecItemUpdate(q, change);
  if (status == errSecItemNotFound) {
    CFDictionarySetValue(q, kSecAttrLabel, l);
    CFDictionarySetValue(q, kSecValueData, data);
    status = SecItemAdd(q, nullptr);
  }
  CFRelease(change);
  CFRelease(q);
  CFRelease(data);
  CFRelease(l);
  CFRelease(a);
  CFRelease(s);
  return static_cast<int32_t>(status);
#else
  (void) service;
  (void) account;
  (void) label;
  (void) bytes;
  (void) length;
  return -4;
#endif
}

int32_t eui_secure_keychain_delete(const char *service, const char *account) {
#if defined(__APPLE__)
  CFStringRef s = text(service);
  CFStringRef a = text(account);
  CFMutableDictionaryRef q = item(s, a);
  OSStatus status = SecItemDelete(q);
  CFRelease(q);
  CFRelease(a);
  CFRelease(s);
  return static_cast<int32_t>(status);
#else
  (void) service;
  (void) account;
  return -4;
#endif
}

uint8_t *eui_secure_dpapi(const uint8_t *bytes, size_t length, const uint8_t *entropy, size_t entropy_length,
                          int32_t protect, size_t *out) {
  *out = 0;
#if defined(_WIN32)
  DATA_BLOB in{static_cast<DWORD>(length), const_cast<BYTE *>(bytes)};
  DATA_BLOB salt{static_cast<DWORD>(entropy_length), const_cast<BYTE *>(entropy)};
  DATA_BLOB result{0, nullptr};
  BOOL ok = protect
    ? CryptProtectData(&in, L"EveryUI key", &salt, nullptr, nullptr, CRYPTPROTECT_UI_FORBIDDEN, &result)
    : CryptUnprotectData(&in, nullptr, &salt, nullptr, nullptr, CRYPTPROTECT_UI_FORBIDDEN, &result);
  if (!ok) return nullptr;
  uint8_t *copy = copied(result.pbData, result.cbData);
  SecureZeroMemory(result.pbData, result.cbData);
  LocalFree(result.pbData);
  *out = result.cbData;
  return copy;
#else
  (void) bytes;
  (void) length;
  (void) entropy;
  (void) entropy_length;
  (void) protect;
  return nullptr;
#endif
}

}  // extern "C"
