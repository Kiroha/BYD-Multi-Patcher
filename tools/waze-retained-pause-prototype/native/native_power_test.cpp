#define RETAINED_HOST_TEST 1
#include "native_power.cpp"
#include <cassert>
#include <cstddef>
#include <string>
#include <sys/mman.h>
#include <thread>

using namespace retained;

struct Fake {
    PowerState state{true, true, false, true, true, true, false, true};
    unsigned cancelled = 0, rearmed = 0;
    bool cancel_fails = false;
    static PowerState read(void* arg) { return static_cast<Fake*>(arg)->state; }
    static void foreground(void* arg) {
        auto& self = *static_cast<Fake*>(arg);
        ++self.cancelled;
        if (!self.cancel_fails) self.state.timer_active = self.state.subscription = self.state.power_flag = false;
    }
    static void background(void* arg) {
        auto& self = *static_cast<Fake*>(arg);
        assert(!self.state.shutting_down && self.state.background && !self.state.subscription);
        ++self.rearmed;
        self.state.timer_active = self.state.subscription = self.state.power_flag = true;
    }
    PowerOps ops() { return {this, read, foreground, background}; }
};

void policy_tests() {
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        assert(f.cancelled == 1 && f.state.background && !f.state.timer_active && !f.state.subscription);
        assert(p.pause(f.ops()) && f.cancelled == 1);
        assert(p.resume(f.ops(), true) && f.rearmed == 1);
        assert(p.resume(f.ops(), true) && f.rearmed == 1);
    }
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        f.state.timer_active = f.state.subscription = true; // Waze background callback ran again.
        assert(p.pause(f.ops()) && f.cancelled == 2);
        assert(p.resume(f.ops(), true) && f.rearmed == 1);
    }
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        f.state.background = false;
        assert(p.resume(f.ops(), true) && f.rearmed == 0);
    }
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        assert(p.resume(f.ops(), false) && f.rearmed == 0);
        assert(p.resume(f.ops(), true) && f.rearmed == 0);
    }
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        f.state.shutting_down = true;
        assert(!p.pause(f.ops()) && !p.resume(f.ops(), true) && f.rearmed == 0);
        f.state.shutting_down = false;
        assert(p.resume(f.ops(), true) && f.rearmed == 0);
    }
    {
        PauseController p; Fake f;
        f.state.initialized = false;
        assert(!p.pause(f.ops()) && !p.resume(f.ops(), true) && f.cancelled == 0 && f.rearmed == 0);
    }
    {
        PauseController p; Fake f;
        f.state.background = false;
        assert(!p.pause(f.ops()) && f.cancelled == 0);
    }
    {
        PauseController p; Fake f;
        f.state.timer_active = f.state.subscription = false;
        assert(p.pause(f.ops()) && f.cancelled == 0);
        assert(p.resume(f.ops(), true) && f.rearmed == 0); // No state owned, nothing to restore.
    }
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        f.state.timer_active = f.state.subscription = true;
        assert(p.resume(f.ops(), true) && f.rearmed == 0); // Waze already restored it.
    }
    {
        PauseController p; Fake f;
        f.cancel_fails = true;
        assert(!p.pause(f.ops()));
        assert(f.cancelled == 1 && p.resume(f.ops(), true) && f.rearmed == 0);
    }
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        f.state.subscription = true;
        assert(!p.resume(f.ops(), true) && f.rearmed == 0); // Never duplicate a live native subscription.
    }
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        f.state.power_flag = f.state.analytics_registered = true; // Deferred post-login analytics.
        assert(!f.state.timer_active && p.pause(f.ops()) && f.cancelled == 1);
        assert(p.resume(f.ops(), true) && f.rearmed == 1 && f.state.analytics_registered);
    }
    {
        PauseController p; Fake f;
        f.state.timer_active=f.state.subscription=false;
        f.state.power_flag=f.state.analytics_registered=true;
        assert(p.pause(f.ops()) && !p.owned() && f.cancelled==0 && f.state.power_flag);
        assert(p.resume(f.ops(),true) && f.rearmed==0); // Analytics alone never grants inactivity ownership.
    }
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        f.state.registry_valid = false;
        assert(!p.pause(f.ops()) && p.owned() && f.cancelled == 1);
        assert(!p.resume(f.ops(), true) && p.owned() && f.rearmed == 0);
        f.state.registry_valid = true;
        assert(p.resume(f.ops(), true) && !p.owned() && f.rearmed == 1);
    }
    {
        PauseController p; Fake f;
        f.state.registry_valid = false;
        assert(!p.pause(f.ops()) && !p.owned() && f.cancelled == 0);
    }
    {
        PauseController p; Fake f;
        assert(p.pause(f.ops()));
        f.state.registry_valid = false;
        assert(!p.resume(f.ops(), false) && !p.owned() && f.rearmed == 0);
    }
}

struct Fixture {
    static constexpr size_t kSize = 0x4a88000;
    unsigned char* bytes;
    Image image;
    Fixture(const char* source) {
        bytes = static_cast<unsigned char*>(mmap(nullptr, kSize, PROT_READ|PROT_WRITE,
                                                MAP_PRIVATE|MAP_ANONYMOUS, -1, 0));
        assert(bytes != MAP_FAILED);
        image.base = reinterpret_cast<uintptr_t>(bytes);
        image.count = 9;
        memcpy(image.headers, kExpectedHeaders, sizeof(kExpectedHeaders));
        FILE* original = fopen(source, "rb");
        assert(original);
        assert(fread(bytes, 1, 64, original) == 64);
        assert(fseek(original, 0x238, SEEK_SET) == 0);
        assert(fread(bytes + 0x238, 1, 0xb8, original) == 0xb8);
        fclose(original);
        memcpy(bytes + 64, kExpectedHeaders, sizeof(kExpectedHeaders));
        for (const auto& guard : kCodeGuards) memcpy(bytes + guard.offset, guard.bytes, guard.size);
        assert(mprotect(bytes, 0x4288000, PROT_READ|PROT_EXEC) == 0);
        const uintptr_t methods[] = {0x2c654f0, 0x2c65674, 0x2c6569c, 0x2c657c0, 0x2c657e4};
        for (size_t i=0;i<5;++i) {
            uintptr_t value=image.base+methods[i];
            memcpy(bytes+kTimerVtable+i*sizeof(uintptr_t),&value,sizeof(value));
        }
        for (const auto& p : image.headers) if (p.p_type==PT_GNU_RELRO) {
            size_t start=p.p_vaddr & ~size_t(4095), end=(p.p_vaddr+p.p_memsz+4095)&~size_t(4095);
            assert(mprotect(bytes+start,end-start,PROT_READ)==0);
        }
    }
    bool valid() {
        FILE* maps = fopen("/proc/self/maps", "re");
        assert(maps);
        bool result = validate_image(image, maps);
        fclose(maps);
        return result;
    }
    void mutate(uintptr_t offset) {
        auto* page = bytes + (offset & ~uintptr_t(4095));
        assert(mprotect(page, 4096, PROT_READ|PROT_WRITE) == 0);
        bytes[offset] ^= 1;
        assert(mprotect(page, 4096, PROT_READ|PROT_EXEC) == 0);
    }
    ~Fixture() { assert(munmap(bytes, kSize) == 0); }
};

struct FakeRegistry {
    void* mutex = nullptr;
    void* map = nullptr;
    bool busy = false, held = false, inactive_present = true, analytics_present = true;
    unsigned locked = 0, unlocked = 0, found = 0;
    uintptr_t inactive[7]{}, analytics[7]{}, buckets[1]{};
    static FakeRegistry* current;
    static bool try_lock(void* mutex) {
        auto& f=*current; assert(mutex==f.mutex && !f.held);
        if(f.busy) return false;
        f.held=true; ++f.locked; return true;
    }
    static void unlock(void* mutex) {
        auto& f=*current; assert(mutex==f.mutex && f.held);
        f.held=false; ++f.unlocked;
    }
    static void* find(void* map,const uintptr_t* key) {
        auto& f=*current; assert(map==f.map && f.held && key[1]==0 && key[2]==0); ++f.found;
        if(key[0]==f.inactive[2]) return f.inactive_present?f.inactive:nullptr;
        assert(key[0]==f.analytics[2]); return f.analytics_present?f.analytics:nullptr;
    }
};
FakeRegistry* FakeRegistry::current=nullptr;

void registry_tests(const char* artifact) {
    Fixture fixture(artifact); assert(fixture.valid());
    FakeRegistry f; FakeRegistry::current=&f;
    f.mutex=fixture.bytes+kTimerSingleton+8; f.map=fixture.bytes+kTimerSingleton+0x58;
    fixture.bytes[kTimerSingletonGuard]=1;
    uintptr_t vtable=fixture.image.base+kTimerVtable;
    memcpy(fixture.bytes+kTimerSingleton,&vtable,sizeof(vtable));
    f.inactive[2]=fixture.image.base+kInactiveCallback;
    f.analytics[2]=fixture.image.base+kAnalyticsCallback;
    f.buckets[0]=reinterpret_cast<uintptr_t>(f.inactive);
    uintptr_t header[]={reinterpret_cast<uintptr_t>(f.buckets),1,reinterpret_cast<uintptr_t>(f.inactive),2};
    memcpy(f.map,header,sizeof(header));
    RegistryOps ops{FakeRegistry::try_lock,FakeRegistry::unlock,FakeRegistry::find};
    auto query=[&] {
        FILE* maps=fopen("/proc/self/maps","re"); assert(maps);
        RegistryState state=query_registry(fixture.image,maps,ops); fclose(maps); return state;
    };
    auto r=query(); assert(r.valid && r.inactive && r.analytics && !f.held && f.locked==f.unlocked);
    f.inactive_present=false;
    r=query(); assert(r.valid && !r.inactive && r.analytics); // Shared flag must not determine callback presence.
    f.busy=true; unsigned calls=f.found;
    r=query(); assert(!r.valid && !strcmp(r.status,"registry_busy") && f.found==calls && !f.held);
    f.busy=false;
    fixture.bytes[kTimerSingletonGuard]=0;
    r=query(); assert(!r.valid && !strcmp(r.status,"registry_uninitialized"));
    fixture.bytes[kTimerSingletonGuard]=1;
    uintptr_t wrong=vtable+8; memcpy(fixture.bytes+kTimerSingleton,&wrong,sizeof(wrong));
    r=query(); assert(!r.valid && !strcmp(r.status,"registry_identity_mismatch"));
    memcpy(fixture.bytes+kTimerSingleton,&vtable,sizeof(vtable));
    header[1]=65537; memcpy(f.map,header,sizeof(header));
    r=query(); assert(!r.valid && !strcmp(r.status,"registry_layout_mismatch") && !f.held);
    header[1]=1; header[0]=1; memcpy(f.map,header,sizeof(header));
    r=query(); assert(!r.valid && !strcmp(r.status,"registry_layout_mismatch") && !f.held);
    header[0]=reinterpret_cast<uintptr_t>(f.buckets); memcpy(f.map,header,sizeof(header));
    f.analytics[3]=1; r=query(); assert(!r.valid && !strcmp(r.status,"registry_key_mismatch") && !f.held);
    f.analytics[3]=0; r=query(); assert(r.valid && !r.inactive && r.analytics);
    auto* page=fixture.bytes+(kTimerVtable&~uintptr_t(4095));
    assert(mprotect(page,4096,PROT_READ|PROT_WRITE)==0);
    uintptr_t saved; memcpy(&saved,fixture.bytes+kTimerVtable,sizeof(saved));
    wrong=saved+4; memcpy(fixture.bytes+kTimerVtable,&wrong,sizeof(wrong));
    assert(mprotect(page,4096,PROT_READ)==0);
    r=query(); assert(!r.valid && !strcmp(r.status,"registry_vtable_mismatch"));
    assert(mprotect(page,4096,PROT_READ|PROT_WRITE)==0);
    memcpy(fixture.bytes+kTimerVtable,&saved,sizeof(saved));
    assert(mprotect(page,4096,PROT_READ)==0);
    assert(query().valid);
    assert(f.locked==f.unlocked);
}

void identity_tests(const char* artifact) {
    Fixture fixture(artifact);
    assert(fixture.valid());
    for (const auto& guard : kCodeGuards) {
        fixture.mutate(guard.offset);
        assert(!fixture.valid());
        fixture.mutate(guard.offset);
        assert(fixture.valid());
        fixture.mutate(guard.offset+guard.size-1);
        assert(!fixture.valid());
        fixture.mutate(guard.offset+guard.size-1);
        assert(fixture.valid());
    }
    for (uintptr_t offset : {uintptr_t(4), uintptr_t(18), uintptr_t(0x2e0)}) {
        fixture.mutate(offset); // Class, architecture, GNU build ID payload.
        assert(!fixture.valid());
        fixture.mutate(offset);
        assert(fixture.valid());
    }
    fixture.image.count = 8;
    assert(!fixture.valid());
    fixture.image.count = 9;
    fixture.image.headers[1].p_flags ^= PF_W;
    assert(!fixture.valid());
    fixture.image.headers[1].p_flags ^= PF_W;
    fixture.image.headers[3].p_vaddr += 4096;
    assert(!fixture.valid());
    fixture.image.headers[3].p_vaddr -= 4096;
    assert(fixture.valid());
    auto* relro=fixture.bytes+(kTimerVtable&~uintptr_t(4095));
    assert(mprotect(relro,4096,PROT_READ|PROT_WRITE)==0);
    assert(!fixture.valid());
    assert(mprotect(relro,4096,PROT_READ)==0);
    assert(fixture.valid());
    assert(mprotect(fixture.bytes + (kForeground & ~uintptr_t(4095)), 4096, PROT_READ|PROT_WRITE|PROT_EXEC) == 0);
    assert(!fixture.valid());
    assert(mprotect(fixture.bytes + (kForeground & ~uintptr_t(4095)), 4096, PROT_READ|PROT_EXEC) == 0);
    assert(fixture.valid());
    auto* data = fixture.bytes + (kTimerActive & ~uintptr_t(4095));
    assert(mprotect(data, 4096, PROT_READ) == 0);
    assert(!fixture.valid());
    assert(mprotect(data, 4096, PROT_READ|PROT_WRITE) == 0);
    assert(fixture.valid());
    FILE* partial = tmpfile();
    assert(partial);
    fprintf(partial, "%lx-%lx r-xp 00000000 00:00 0\n", fixture.image.base, fixture.image.base + 4096);
    fflush(partial);
    assert(!validate_image(fixture.image, partial));
    fclose(partial);

    dl_phdr_info info{};
    info.dlpi_name = "/some/split.apk!/lib/arm64-v8a/libwaze.so";
    info.dlpi_addr = fixture.image.base;
    info.dlpi_phnum = 9;
    info.dlpi_phdr = fixture.image.headers;
    Search search;
    find_waze(&info, sizeof(info), &search);
    assert(search.matches == 1 && search.image.base == fixture.image.base);
    find_waze(&info, sizeof(info), &search);
    assert(search.matches == 2); // Resolver rejects ambiguity, including bridge duplicates.
    info.dlpi_name = "/some/libwaze.so.fake";
    find_waze(&info, sizeof(info), &search);
    assert(search.matches == 2);
    info.dlpi_name = "/some/libwaze.so";
    info.dlpi_phnum = 8;
    Search invalid;
    find_waze(&info, sizeof(info), &invalid);
    assert(invalid.matches == 1 && invalid.image.count == 0);
    assert(!validate_image(invalid.image, nullptr));
    uintptr_t address;
    assert(!checked_add(UINTPTR_MAX, 1, &address));
    assert(!spans(UINTPTR_MAX, 1, 0, 1));
    assert(!spans(100, 10, 110, 1));
    assert(spans(100, 10, 109, 1));
}

void dispatcher_tests() {
    char output[192];
    diagnostic(output, sizeof(output));
    assert(!strcmp(output, "guard=wrong_thread;bound=0;thread=wrong"));
    assert(!on_native_thread() && !run_pause() && !run_resume(true));
    assert(bind_thread() && bind_thread() && on_native_thread());
    std::thread foreign([] {
        char output[192];
        diagnostic(output, sizeof(output));
        assert(!strcmp(output, "guard=wrong_thread;bound=1;thread=wrong"));
        assert(!bind_thread() && !on_native_thread() && !run_pause() && !run_resume(true));
    });
    foreign.join();
    assert(!run_pause() && !run_resume(true)); // Real host has no matching ARM64 libwaze.
    diagnostic(output, sizeof(output));
    assert(!strcmp(output, "guard=library_missing;bound=1;thread=ok"));
}

int main(int argc, char** argv) {
    assert(argc == 2);
    policy_tests();
    identity_tests(argv[1]);
    registry_tests(argv[1]);
    dispatcher_tests();
    puts("PASS: exact callback registry, delayed analytics, busy ownership, lifecycle rearm, explicit exit, guard mutations, RELRO/mappings, dispatcher affinity");
}
