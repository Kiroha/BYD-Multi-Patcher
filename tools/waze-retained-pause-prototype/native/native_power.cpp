// Retains Waze's background power state without changing its global visibility.
#include <atomic>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <elf.h>
#include <jni.h>
#include <link.h>
#include <sys/syscall.h>
#include <unistd.h>
#include "waze_guards.h"

namespace retained {
constexpr uintptr_t kForeground = 0x2e73de4;
constexpr uintptr_t kBackground = 0x2e73f00;
constexpr uintptr_t kInitialized = 0x4813510;
constexpr uintptr_t kTimerActive = 0x4813514;
constexpr uintptr_t kSubscription = 0x4813560;
constexpr uintptr_t kAppBackground = 0x45f2bd0;
constexpr uintptr_t kShuttingDown = 0x45f3d50;
constexpr uintptr_t kTimerSingletonGuard = 0x45f34c0;
constexpr uintptr_t kTimerSingleton = 0x45f34c8;
constexpr uintptr_t kTimerVtable = 0x428da88;
constexpr uintptr_t kRegistryFind = 0x2c65a08;
constexpr uintptr_t kRegistryTryLock = 0x4248510;
constexpr uintptr_t kRegistryUnlock = 0x4248534;
constexpr uintptr_t kInactiveCallback = 0x2e73e54;
constexpr uintptr_t kAnalyticsCallback = 0x2e74184;

struct PowerState {
    bool initialized, background, shutting_down, timer_active, subscription;
    bool registry_valid = true, analytics_registered = false, power_flag = false;
    const char* registry_status = "ok";
};
struct PowerOps {
    void* context;
    PowerState (*read)(void*);
    void (*foreground)(void*);
    void (*background)(void*);
};

// Called exclusively on the bound native dispatcher, including all readbacks.
class PauseController {
    bool owns_background_ = false;
public:
    bool owned() const { return owns_background_; }
    bool pause(const PowerOps& ops) {
        PowerState state = ops.read(ops.context);
        if (!state.registry_valid) return false;
        if (!state.initialized || !state.background || state.shutting_down) {
            if (!state.initialized || state.shutting_down) owns_background_ = false;
            return false;
        }
        if (state.timer_active || state.subscription) {
            // Repeated background lifecycle notifications may have armed it again.
            owns_background_ = true;
            ops.foreground(ops.context);
        }
        state = ops.read(ops.context);
        return state.registry_valid && state.initialized && state.background && !state.shutting_down &&
               !state.timer_active && !state.subscription;
    }
    bool resume(const PowerOps& ops, bool allow_background_rearm) {
        const bool owned = owns_background_;
        if (!allow_background_rearm) owns_background_ = false;
        PowerState state = ops.read(ops.context);
        if (!state.registry_valid) return false;
        if (!state.initialized || state.shutting_down) { owns_background_ = false; return false; }
        if (owned && allow_background_rearm && state.background && !state.timer_active) {
            if (state.subscription) return false;
            // The real foreground hook uses false; it must not recreate a background timer.
            ops.background(ops.context);
            state = ops.read(ops.context);
            const bool restored = state.registry_valid && state.initialized && !state.shutting_down && state.timer_active;
            if (restored) owns_background_ = false;
            return restored;
        }
        owns_background_ = false;
        return true;
    }
};

bool checked_add(uintptr_t base, uint64_t offset, uintptr_t* result) {
    if (offset > UINTPTR_MAX - base) return false;
    *result = base + static_cast<uintptr_t>(offset);
    return true;
}
bool spans(uintptr_t start, uint64_t length, uintptr_t address, size_t size) {
    uintptr_t end, wanted_end;
    return size && checked_add(start, length, &end) && checked_add(address, size, &wanted_end) &&
           address >= start && wanted_end <= end;
}

// Check actual page protections, not only the flags stored in the ELF headers.
bool mapped_range(FILE* maps, uintptr_t address, size_t size, bool executable, bool writable) {
    uintptr_t end;
    if (!maps || !size || !checked_add(address, size, &end)) return false;
    rewind(maps);
    char line[1024];
    uintptr_t cursor = address;
    unsigned lines = 0;
    while (fgets(line, sizeof(line), maps) && ++lines <= 16384) {
        unsigned long long low, high;
        char permissions[5] = {};
        if (sscanf(line, "%llx-%llx %4s", &low, &high, permissions) != 3) continue;
        if (low > UINTPTR_MAX || high > UINTPTR_MAX || high <= low) return false;
        if (high <= cursor) continue;
        if (low > cursor) return false;
        if (permissions[0] != 'r' || (permissions[1] == 'w') != writable ||
            (permissions[2] == 'x') != executable || permissions[3] != 'p') return false;
        if (high >= end) return true;
        cursor = static_cast<uintptr_t>(high);
    }
    return false;
}

struct Image {
    uintptr_t base = 0;
    Elf64_Phdr headers[9] = {};
    size_t count = 0;
};
struct Search { Image image; unsigned matches = 0; };
int find_waze(dl_phdr_info* info, size_t, void* opaque) {
    if (!info || !info->dlpi_name) return 0;
    const char* leaf = strrchr(info->dlpi_name, '/');
    leaf = leaf ? leaf + 1 : info->dlpi_name;
    if (strcmp(leaf, "libwaze.so")) return 0;
    auto& search = *static_cast<Search*>(opaque);
    ++search.matches;
    if (info->dlpi_phnum != 9 || !info->dlpi_phdr) return 0;
    search.image.base = info->dlpi_addr;
    search.image.count = info->dlpi_phnum;
    memcpy(search.image.headers, info->dlpi_phdr, sizeof(search.image.headers));
    return 0;
}

bool elf_range(const Image& image, uintptr_t offset, size_t size, bool executable, bool writable) {
    for (size_t i = 0; i < image.count; ++i) {
        const auto& p = image.headers[i];
        if (p.p_type == PT_LOAD && (p.p_flags & PF_R) &&
            bool(p.p_flags & PF_X) == executable && bool(p.p_flags & PF_W) == writable &&
            spans(p.p_vaddr, p.p_memsz, offset, size)) return true;
    }
    return false;
}
bool safe_range(const Image& image, FILE* maps, uintptr_t offset, size_t size,
                bool executable, bool writable) {
    uintptr_t address;
    return checked_add(image.base, offset, &address) &&
           elf_range(image, offset, size, executable, writable) &&
           mapped_range(maps, address, size, executable, writable);
}

bool safe_relro_range(const Image& image, FILE* maps, uintptr_t offset, size_t size) {
    bool loaded = false, relro = false;
    for (size_t i = 0; i < image.count; ++i) {
        const auto& p = image.headers[i];
        if (p.p_type == PT_LOAD && (p.p_flags & PF_R) && !(p.p_flags & PF_X)
            && spans(p.p_vaddr, p.p_memsz, offset, size)) loaded = true;
        if (p.p_type == PT_GNU_RELRO && spans(p.p_vaddr, p.p_memsz, offset, size)) relro = true;
    }
    uintptr_t address;
    return loaded && relro && checked_add(image.base, offset, &address)
        && mapped_range(maps, address, size, false, false);
}

bool validate_image(const Image& image, FILE* maps) {
    if (!image.base || image.count != 9 ||
        memcmp(image.headers, kExpectedHeaders, sizeof(kExpectedHeaders))) return false;
    if (!safe_range(image, maps, 0, sizeof(Elf64_Ehdr), true, false)) return false;
    Elf64_Ehdr header;
    memcpy(&header, reinterpret_cast<const void*>(image.base), sizeof(header));
    const unsigned char prefix[] = {0x7f, 'E', 'L', 'F', ELFCLASS64, ELFDATA2LSB, EV_CURRENT};
    if (memcmp(header.e_ident, prefix, sizeof(prefix)) || header.e_type != ET_DYN ||
        header.e_machine != EM_AARCH64 || header.e_version != EV_CURRENT ||
        header.e_phoff != 64 || header.e_ehsize != 64 ||
        header.e_phentsize != sizeof(Elf64_Phdr) || header.e_phnum != 9) return false;
    if (!safe_range(image, maps, header.e_phoff, sizeof(kExpectedHeaders), true, false) ||
        memcmp(reinterpret_cast<const void*>(image.base + header.e_phoff), kExpectedHeaders,
               sizeof(kExpectedHeaders))) return false;

    bool found_id = false;
    for (const auto& p : image.headers) {
        if (p.p_type != PT_NOTE) continue;
        if (!safe_range(image, maps, p.p_vaddr, p.p_filesz, true, false)) return false;
        size_t pos = 0;
        const auto* notes = reinterpret_cast<const unsigned char*>(image.base + p.p_vaddr);
        while (pos < p.p_filesz) {
            if (p.p_filesz - pos < sizeof(Elf64_Nhdr)) return false;
            Elf64_Nhdr note;
            memcpy(&note, notes + pos, sizeof(note));
            pos += sizeof(note);
            const uint64_t name_size = (uint64_t(note.n_namesz) + 3) & ~uint64_t(3);
            const uint64_t desc_size = (uint64_t(note.n_descsz) + 3) & ~uint64_t(3);
            if (name_size > p.p_filesz - pos || desc_size > p.p_filesz - pos - name_size) return false;
            if (note.n_type == NT_GNU_BUILD_ID && note.n_namesz == 4 &&
                !memcmp(notes + pos, "GNU\0", 4)) {
                if (found_id || note.n_descsz != sizeof(kBuildId) ||
                    memcmp(notes + pos + name_size, kBuildId, sizeof(kBuildId))) return false;
                found_id = true;
            }
            pos += static_cast<size_t>(name_size + desc_size);
        }
    }
    if (!found_id) return false;
    for (const auto& guard : kCodeGuards) {
        if (!safe_range(image, maps, guard.offset, guard.size, true, false) ||
            memcmp(reinterpret_cast<const void*>(image.base + guard.offset), guard.bytes, guard.size)) return false;
    }
    const uintptr_t fields[] = {kInitialized, kTimerActive, kAppBackground, kShuttingDown};
    for (uintptr_t field : fields) {
        if (!safe_range(image, maps, field, 1, false, true)) return false;
    }
    return safe_range(image, maps, kSubscription, 16, false, true)
        && safe_range(image, maps, kTimerSingletonGuard, 8, false, true)
        && safe_range(image, maps, kTimerSingleton, 0xb0, false, true)
        && safe_relro_range(image, maps, kTimerVtable, 5 * sizeof(uintptr_t));
}

bool resolve_image(Image* image, const char** reason = nullptr) {
    auto result = [reason](bool success, const char* status) {
        if (reason) *reason = status;
        return success;
    };
#if !defined(__aarch64__) && !defined(RETAINED_HOST_TEST)
    (void)image;
    return result(false, "unsupported_abi");
#else
    Search search;
    dl_iterate_phdr(find_waze, &search);
    if (search.matches != 1) return result(false, search.matches ? "library_ambiguous" : "library_missing");
    FILE* maps = fopen("/proc/self/maps", "re");
    if (!maps) return result(false, "maps_unreadable");
    const bool valid = validate_image(search.image, maps);
    fclose(maps);
    if (valid) *image = search.image;
    return result(valid, valid ? "ok" : "identity_or_mapping_mismatch");
#endif
}

struct RegistryState { bool valid = false, inactive = false, analytics = false; const char* status = "registry_unavailable"; };
struct RegistryOps {
    bool (*try_lock)(void*);
    void (*unlock)(void*);
    void* (*find)(void*, const uintptr_t*);
};
uintptr_t untag(uintptr_t pointer) {
#if defined(__aarch64__)
    return pointer & uintptr_t(0x00ffffffffffffffULL);
#else
    return pointer;
#endif
}
bool heap_range(FILE* maps, uintptr_t pointer, size_t size) {
    uintptr_t address = untag(pointer);
    return address && !(address & 7) && mapped_range(maps, address, size, false, true);
}
RegistryState query_registry(const Image& image, FILE* maps, const RegistryOps& ops) {
    const uintptr_t object = image.base + kTimerSingleton;
    const auto* initialized = reinterpret_cast<const unsigned char*>(image.base + kTimerSingletonGuard);
    if (!(__atomic_load_n(initialized, __ATOMIC_ACQUIRE) & 1))
        return {false, false, false, "registry_uninitialized"};
    uintptr_t vtable;
    memcpy(&vtable, reinterpret_cast<const void*>(object), sizeof(vtable));
    if (vtable != image.base + kTimerVtable)
        return {false, false, false, "registry_identity_mismatch"};
    const uintptr_t expected[] = {0x2c654f0, 0x2c65674, 0x2c6569c, 0x2c657c0, 0x2c657e4};
    for (size_t i = 0; i < 5; ++i) {
        uintptr_t actual;
        memcpy(&actual, reinterpret_cast<const void*>(vtable + i * sizeof(uintptr_t)), sizeof(actual));
        if (actual != image.base + expected[i]) return {false, false, false, "registry_vtable_mismatch"};
    }
    void* mutex = reinterpret_cast<void*>(object + 8);
    if (!ops.try_lock(mutex)) return {false, false, false, "registry_busy"};
    RegistryState result{true, false, false, "ok"};
    auto* map = reinterpret_cast<void*>(object + 0x58);
    uintptr_t header[4];
    memcpy(header, map, sizeof(header));
    // The frozen native find traverses this map; reject malformed bucket metadata before entering it.
    if (header[1] > 65536 || header[3] > 65536 || (!header[1] && (header[0] || header[2] || header[3]))
        || (header[1] && !heap_range(maps, header[0], header[1] * sizeof(uintptr_t)))) {
        result = {false, false, false, "registry_layout_mismatch"};
    } else {
        const uintptr_t callbacks[] = {kInactiveCallback, kAnalyticsCallback};
        bool* outputs[] = {&result.inactive, &result.analytics};
        for (size_t i = 0; i < 2; ++i) {
            const uintptr_t key[] = {image.base + callbacks[i], 0, 0};
            void* node = ops.find(map, key);
            if (!node) continue;
            if (!heap_range(maps, reinterpret_cast<uintptr_t>(node), 0x38)) {
                result = {false, false, false, "registry_node_mismatch"}; break;
            }
            uintptr_t found_key[3];
            memcpy(found_key, static_cast<const unsigned char*>(node) + 0x10, sizeof(found_key));
            if (memcmp(key, found_key, sizeof(key))) {
                result = {false, false, false, "registry_key_mismatch"}; break;
            }
            *outputs[i] = true;
        }
    }
    ops.unlock(mutex);
    return result;
}
RegistryState query_registry(const Image& image) {
    FILE* maps = fopen("/proc/self/maps", "re");
    if (!maps) return {false, false, false, "registry_maps_unreadable"};
    RegistryOps ops{reinterpret_cast<bool (*)(void*)>(image.base + kRegistryTryLock),
                    reinterpret_cast<void (*)(void*)>(image.base + kRegistryUnlock),
                    reinterpret_cast<void* (*)(void*, const uintptr_t*)>(image.base + kRegistryFind)};
    RegistryState result = query_registry(image, maps, ops);
    fclose(maps);
    return result;
}
PowerState read_power(void* context) {
    uintptr_t base = static_cast<Image*>(context)->base;
    auto byte = [base](uintptr_t offset) { return *reinterpret_cast<const volatile unsigned char*>(base + offset) != 0; };
    const auto* sub = reinterpret_cast<const volatile uintptr_t*>(base + kSubscription);
    RegistryState registry = query_registry(*static_cast<Image*>(context));
    return {byte(kInitialized), byte(kAppBackground), byte(kShuttingDown), registry.inactive,
            sub[0] != 0 || sub[1] != 0, registry.valid, registry.analytics,
            byte(kTimerActive), registry.status};
}
void call_foreground(void* context) {
    reinterpret_cast<void (*)()>(static_cast<Image*>(context)->base + kForeground)();
}
void call_background(void* context) {
    reinterpret_cast<void (*)()>(static_cast<Image*>(context)->base + kBackground)();
}

std::atomic<pid_t> g_native_tid{0};
PauseController g_controller;
bool bind_thread() {
    pid_t current = static_cast<pid_t>(syscall(SYS_gettid));
    pid_t expected = 0;
    return current > 0 && (g_native_tid.compare_exchange_strong(expected, current) || expected == current);
}
bool on_native_thread() {
    return g_native_tid.load() == static_cast<pid_t>(syscall(SYS_gettid));
}
bool run_pause() {
    if (!on_native_thread()) return false;
    Image image;
    if (!resolve_image(&image)) return false;
    return g_controller.pause({&image, read_power, call_foreground, call_background});
}
bool run_resume(bool allow_background_rearm) {
    if (!on_native_thread()) return false;
    Image image;
    if (!resolve_image(&image)) return false;
    return g_controller.resume({&image, read_power, call_foreground, call_background}, allow_background_rearm);
}
void diagnostic(char* output, size_t capacity) {
    const bool bound = g_native_tid.load() != 0;
    if (!on_native_thread()) {
        snprintf(output, capacity, "guard=wrong_thread;bound=%d;thread=wrong", bound);
        return;
    }
    Image image;
    const char* reason;
    if (!resolve_image(&image, &reason)) {
        snprintf(output, capacity, "guard=%s;bound=1;thread=ok", reason);
        return;
    }
    const PowerState state = read_power(&image);
    if (!state.registry_valid) {
        snprintf(output, capacity,
                 "guard=ok;registry=%s;owned=%d;inactivityRegistered=unknown;analyticsRegistered=unknown",
                 state.registry_status, g_controller.owned());
        return;
    }
    snprintf(output, capacity,
             "guard=ok;registry=%s;bound=1;thread=ok;owned=%d;init=%d;bg=%d;powerFlag=%d;inactivityRegistered=%d;analyticsRegistered=%d;subscription=%d;shutdown=%d",
             state.registry_status,
             g_controller.owned(), state.initialized, state.background, state.power_flag,
             state.timer_active, state.analytics_registered, state.subscription, state.shutting_down);
}
}  // namespace retained

extern "C" JNIEXPORT jboolean JNICALL
Java_com_byd_waze_pause_NativePower_bindCurrentThreadNative(JNIEnv*, jclass) {
    return retained::bind_thread() ? JNI_TRUE : JNI_FALSE;
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_byd_waze_pause_NativePower_pauseNative(JNIEnv*, jclass) {
    return retained::run_pause() ? JNI_TRUE : JNI_FALSE;
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_byd_waze_pause_NativePower_resumeNative(JNIEnv*, jclass, jboolean allow_background_rearm) {
    return retained::run_resume(allow_background_rearm == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_byd_waze_pause_NativePower_diagnosticNative(JNIEnv* env, jclass) {
    char output[192];
    retained::diagnostic(output, sizeof(output));
    return env->NewStringUTF(output);
}
