#include <jni.h>

#include <sys/prctl.h>
#include <linux/capability.h>
#include <pwd.h>
#include <unistd.h>
#include <sys/wait.h>

#include <android/log.h>
#include <cstring>
#include <string>

#include "ksu.h"
#include "logging.h"

extern "C"
JNIEXPORT jint JNICALL
Java_com_sukisu_ultra_Natives_getVersion(JNIEnv *env, jobject) {
    uint32_t version = get_version();
    if (version > 0) {
        return static_cast<jint>(version);
    }
    // try legacy method as fallback
    return static_cast<jint>(legacy_get_info().first);
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_sukisu_ultra_Natives_getKernelUAPIVersion(JNIEnv *env, jobject) {
    return get_kernel_uapi_version();
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_sukisu_ultra_Natives_getManagerUAPIVersion(JNIEnv *env, jobject) {
    return get_manager_uapi_version();
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_sukisu_ultra_Natives_getSuperuserCount(JNIEnv *env, jobject) {
    struct ksu_new_get_allow_list_cmd cmd = {
        .count = 0
    };
    bool result = get_allow_list(&cmd);
    return result ? cmd.total_count : 0;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isSafeMode(JNIEnv *env, jclass clazz) {
    return is_safe_mode();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isLkmMode(JNIEnv *env, jclass clazz) {
    return is_lkm_mode();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isLkmBundled(JNIEnv *env, jclass clazz) {
    return is_lkm_bundled();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isLateLoadMode(JNIEnv *env, jclass clazz) {
    return is_late_load_mode();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isManager(JNIEnv *env, jclass clazz) {
    return is_manager();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isPrBuild(JNIEnv *env, jclass clazz) {
    return is_pr_build();
}

static void fillIntArray(JNIEnv *env, jobject list, int *data, int count) {
    auto cls = env->GetObjectClass(list);
    auto add = env->GetMethodID(cls, "add", "(Ljava/lang/Object;)Z");
    auto integerCls = env->FindClass("java/lang/Integer");
    auto constructor = env->GetMethodID(integerCls, "<init>", "(I)V");
    for (int i = 0; i < count; ++i) {
        auto integer = env->NewObject(integerCls, constructor, data[i]);
        env->CallBooleanMethod(list, add, integer);
    }
}

static void addIntToList(JNIEnv *env, jobject list, int ele) {
    auto cls = env->GetObjectClass(list);
    auto add = env->GetMethodID(cls, "add", "(Ljava/lang/Object;)Z");
    auto integerCls = env->FindClass("java/lang/Integer");
    auto constructor = env->GetMethodID(integerCls, "<init>", "(I)V");
    auto integer = env->NewObject(integerCls, constructor, ele);
    env->CallBooleanMethod(list, add, integer);
}

static uint64_t capListToBits(JNIEnv *env, jobject list) {
    auto cls = env->GetObjectClass(list);
    auto get = env->GetMethodID(cls, "get", "(I)Ljava/lang/Object;");
    auto size = env->GetMethodID(cls, "size", "()I");
    auto listSize = env->CallIntMethod(list, size);
    auto integerCls = env->FindClass("java/lang/Integer");
    auto intValue = env->GetMethodID(integerCls, "intValue", "()I");
    uint64_t result = 0;
    for (int i = 0; i < listSize; ++i) {
        auto integer = env->CallObjectMethod(list, get, i);
        int data = env->CallIntMethod(integer, intValue);

        if (cap_valid(data)) {
            result |= (1ULL << data);
        }
    }

    return result;
}

static int getListSize(JNIEnv *env, jobject list) {
    auto cls = env->GetObjectClass(list);
    auto size = env->GetMethodID(cls, "size", "()I");
    return env->CallIntMethod(list, size);
}

static void fillArrayWithList(JNIEnv *env, jobject list, int *data, int count) {
    auto cls = env->GetObjectClass(list);
    auto get = env->GetMethodID(cls, "get", "(I)Ljava/lang/Object;");
    auto integerCls = env->FindClass("java/lang/Integer");
    auto intValue = env->GetMethodID(integerCls, "intValue", "()I");
    for (int i = 0; i < count; ++i) {
        auto integer = env->CallObjectMethod(list, get, i);
        data[i] = env->CallIntMethod(integer, intValue);
    }
}

// 把 src 拷进有界缓冲区；src 为 nullptr 或长度 >= dstSize 时直接拒绝，绝不截断。
// 截断后的字符串可能恰好满足内核侧的长度/格式校验，等于把非法参数洗成合法参数
// （与 dynamicManagerCall 里对 pkg/hash 的处理同一思路）。
static bool copyBounded(char *dst, size_t dstSize, const char *src) {
    if (src == nullptr || dstSize == 0) return false;
    size_t len = strlen(src);
    if (len >= dstSize) return false;
    memcpy(dst, src, len);
    dst[len] = '\0';
    return true;
}

extern "C"
JNIEXPORT jobject JNICALL
Java_com_sukisu_ultra_Natives_getAppProfile(JNIEnv *env, jobject, jstring pkg, jint uid) {
    // pkg 可能为 null（Kotlin 签名 key: String?），先判空再取 UTF-8 字节长度。
    // 注意：GetStringLength 是 UTF-16 码元数，多字节字符的 UTF-8 字节数可能更大，
    // 长度上限必须用 GetStringUTFLength 比对，否则存在越界写窗口。
    if (pkg == nullptr || env->GetStringUTFLength(pkg) >= KSU_MAX_PACKAGE_NAME) {
        return nullptr;
    }

    auto cpkg = env->GetStringUTFChars(pkg, nullptr);
    if (cpkg == nullptr) {
        return nullptr;
    }

    p_key_t key = {};
    if (!copyBounded(key, sizeof(key), cpkg)) {
        env->ReleaseStringUTFChars(pkg, cpkg);
        return nullptr;
    }
    env->ReleaseStringUTFChars(pkg, cpkg);

    app_profile profile = {};
    profile.version = KSU_APP_PROFILE_VER;

    copyBounded(profile.key, sizeof(profile.key), key);
    profile.curr_uid = uid;

    bool useDefaultProfile = get_app_profile(&profile) != 0;

    auto cls = env->FindClass("com/sukisu/ultra/Natives$Profile");
    auto constructor = env->GetMethodID(cls, "<init>", "()V");
    auto obj = env->NewObject(cls, constructor);
    auto keyField = env->GetFieldID(cls, "name", "Ljava/lang/String;");
    auto currentUidField = env->GetFieldID(cls, "currentUid", "I");
    auto allowSuField = env->GetFieldID(cls, "allowSu", "Z");

    auto rootUseDefaultField = env->GetFieldID(cls, "rootUseDefault", "Z");
    auto rootTemplateField = env->GetFieldID(cls, "rootTemplate", "Ljava/lang/String;");

    auto uidField = env->GetFieldID(cls, "uid", "I");
    auto gidField = env->GetFieldID(cls, "gid", "I");
    auto groupsField = env->GetFieldID(cls, "groups", "Ljava/util/List;");
    auto capabilitiesField = env->GetFieldID(cls, "capabilities", "Ljava/util/List;");
    auto domainField = env->GetFieldID(cls, "context", "Ljava/lang/String;");
    auto namespacesField = env->GetFieldID(cls, "namespace", "I");
    jfieldID flagsField = env->GetFieldID(cls, "flags", "J");

    auto nonRootUseDefaultField = env->GetFieldID(cls, "nonRootUseDefault", "Z");
    auto umountModulesField = env->GetFieldID(cls, "umountModules", "Z");

    env->SetObjectField(obj, keyField, env->NewStringUTF(profile.key));
    env->SetIntField(obj, currentUidField, profile.curr_uid);

    if (useDefaultProfile) {
        // no profile found, so just use default profile:
        // don't allow root and use default profile!
        LOGD("use default profile for: %s, %d", key, uid);

        // allow_su = false
        // non root use default = true
        env->SetBooleanField(obj, allowSuField, false);
        env->SetBooleanField(obj, nonRootUseDefaultField, true);

        return obj;
    }

    auto allowSu = profile.allow_su;

    if (allowSu) {
        env->SetBooleanField(obj, rootUseDefaultField, (jboolean) profile.rp_config.use_default);
        if (strlen(profile.rp_config.template_name) > 0) {
            env->SetObjectField(obj, rootTemplateField,
                    env->NewStringUTF(profile.rp_config.template_name));
        }

        env->SetIntField(obj, uidField, profile.rp_config.profile.uid);
        env->SetIntField(obj, gidField, profile.rp_config.profile.gid);

        jobject groupList = env->GetObjectField(obj, groupsField);
        int groupCount = static_cast<int>(profile.rp_config.profile.groups_count);
        if (groupCount > KSU_MAX_GROUPS) {
            LOGD("kernel group count too large: %d???", groupCount);
            groupCount = KSU_MAX_GROUPS;
        }
        fillIntArray(env, groupList, profile.rp_config.profile.groups, groupCount);

        jobject capList = env->GetObjectField(obj, capabilitiesField);
        for (int i = 0; i <= CAP_LAST_CAP; i++) {
            if (profile.rp_config.profile.capabilities.effective & (1ULL << i)) {
                addIntToList(env, capList, i);
            }
        }

        env->SetObjectField(obj, domainField,
                env->NewStringUTF(profile.rp_config.profile.selinux_domain));
        env->SetIntField(obj, namespacesField, profile.rp_config.profile.namespaces);
        env->SetBooleanField(obj, allowSuField, profile.allow_su);
        env->SetLongField(obj, flagsField, (jlong) profile.rp_config.profile.flags);
    } else {
        env->SetBooleanField(obj, nonRootUseDefaultField,
                (jboolean) profile.nrp_config.use_default);
        env->SetBooleanField(obj, umountModulesField, profile.nrp_config.profile.umount_modules);
    }

    return obj;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_setAppProfile(JNIEnv *env, jobject clazz, jobject profile) {
    auto cls = env->FindClass("com/sukisu/ultra/Natives$Profile");

    auto keyField = env->GetFieldID(cls, "name", "Ljava/lang/String;");
    auto currentUidField = env->GetFieldID(cls, "currentUid", "I");
    auto allowSuField = env->GetFieldID(cls, "allowSu", "Z");

    auto rootUseDefaultField = env->GetFieldID(cls, "rootUseDefault", "Z");
    auto rootTemplateField = env->GetFieldID(cls, "rootTemplate", "Ljava/lang/String;");

    auto uidField = env->GetFieldID(cls, "uid", "I");
    auto gidField = env->GetFieldID(cls, "gid", "I");
    auto groupsField = env->GetFieldID(cls, "groups", "Ljava/util/List;");
    auto capabilitiesField = env->GetFieldID(cls, "capabilities", "Ljava/util/List;");
    auto domainField = env->GetFieldID(cls, "context", "Ljava/lang/String;");
    auto namespacesField = env->GetFieldID(cls, "namespace", "I");
    jfieldID flagsField = env->GetFieldID(cls, "flags", "J");

    auto nonRootUseDefaultField = env->GetFieldID(cls, "nonRootUseDefault", "Z");
    auto umountModulesField = env->GetFieldID(cls, "umountModules", "Z");

    auto key = env->GetObjectField(profile, keyField);
    if (!key) {
        return false;
    }
    if (env->GetStringUTFLength((jstring) key) >= KSU_MAX_PACKAGE_NAME) {
        return false;
    }

    auto cpkg = env->GetStringUTFChars((jstring) key, nullptr);
    if (cpkg == nullptr) {
        return false;
    }
    p_key_t p_key = {};
    if (!copyBounded(p_key, sizeof(p_key), cpkg)) {
        env->ReleaseStringUTFChars((jstring) key, cpkg);
        return false;
    }
    env->ReleaseStringUTFChars((jstring) key, cpkg);

    auto currentUid = env->GetIntField(profile, currentUidField);

    auto uid = env->GetIntField(profile, uidField);
    auto gid = env->GetIntField(profile, gidField);
    auto groups = env->GetObjectField(profile, groupsField);
    auto capabilities = env->GetObjectField(profile, capabilitiesField);
    auto domain = env->GetObjectField(profile, domainField);
    auto allowSu = env->GetBooleanField(profile, allowSuField);
    auto umountModules = env->GetBooleanField(profile, umountModulesField);

    app_profile p = {};
    p.version = KSU_APP_PROFILE_VER;

    copyBounded(p.key, sizeof(p.key), p_key);
    p.allow_su = allowSu;
    p.curr_uid = currentUid;

    if (allowSu) {
        p.rp_config.use_default = env->GetBooleanField(profile, rootUseDefaultField);
        auto templateName = env->GetObjectField(profile, rootTemplateField);
        if (templateName) {
            auto ctemplateName = env->GetStringUTFChars((jstring) templateName, nullptr);
            if (ctemplateName == nullptr) return false;
            if (!copyBounded(p.rp_config.template_name, sizeof(p.rp_config.template_name), ctemplateName)) {
                env->ReleaseStringUTFChars((jstring) templateName, ctemplateName);
                return false;
            }
            env->ReleaseStringUTFChars((jstring) templateName, ctemplateName);
        }

        p.rp_config.profile.uid = uid;
        p.rp_config.profile.gid = gid;

        int groups_count = getListSize(env, groups);
        if (groups_count > KSU_MAX_GROUPS) {
            LOGD("groups count too large: %d", groups_count);
            return false;
        }
        p.rp_config.profile.groups_count = groups_count;
        fillArrayWithList(env, groups, p.rp_config.profile.groups, groups_count);

        p.rp_config.profile.capabilities.effective = capListToBits(env, capabilities);

        if (domain == nullptr) return false;
        auto cdomain = env->GetStringUTFChars((jstring) domain, nullptr);
        if (cdomain == nullptr) return false;
        if (!copyBounded(p.rp_config.profile.selinux_domain,
                         sizeof(p.rp_config.profile.selinux_domain), cdomain)) {
            env->ReleaseStringUTFChars((jstring) domain, cdomain);
            return false;
        }
        env->ReleaseStringUTFChars((jstring) domain, cdomain);

        p.rp_config.profile.namespaces = env->GetIntField(profile, namespacesField);

        p.rp_config.profile.flags = env->GetLongField(profile, flagsField);
    } else {
        p.nrp_config.use_default = env->GetBooleanField(profile, nonRootUseDefaultField);
        p.nrp_config.profile.umount_modules = umountModules;
    }

    return set_app_profile(&p);
}
extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_uidShouldUmount(JNIEnv *env, jobject thiz, jint uid) {
    return uid_should_umount(uid);
}
extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isSuEnabled(JNIEnv *env, jobject thiz) {
    return is_su_enabled();
}
extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_setSuEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    return set_su_enabled(enabled);
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isKernelUmountEnabled(JNIEnv *env, jobject thiz) {
    return is_kernel_umount_enabled();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_setKernelUmountEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    return set_kernel_umount_enabled(enabled);
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isSelinuxHideEnabled(JNIEnv *env, jobject thiz) {
    return is_selinux_hide_enabled();
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_sukisu_ultra_Natives_setSelinuxHideEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    return set_selinux_hide_enabled(enabled);
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isMountHideEnabled(JNIEnv *env, jobject thiz) {
    return is_mount_hide_enabled();
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_sukisu_ultra_Natives_setMountHideEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    return set_mount_hide_enabled(enabled);
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_isAvcSpoofEnabled(JNIEnv *env, jobject thiz) {
    return is_avc_spoof_enabled();
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_sukisu_ultra_Natives_setAvcSpoofEnabled(JNIEnv *env, jobject thiz, jboolean enabled) {
    return set_avc_spoof_enabled(enabled) == 0;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_sukisu_ultra_Natives_getUserName(JNIEnv *env, jobject thiz, jint uid) {
    struct passwd *pw = getpwuid((uid_t) uid);
    if (pw && pw->pw_name && pw->pw_name[0] != '\0') {
        return env->NewStringUTF(pw->pw_name);
    }
    return nullptr;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_sukisu_ultra_Natives_dynamicManagerCall(JNIEnv *env, jobject, jint op, jboolean enabled,
                                               jstring pkg, jint certSize, jint uid, jstring hash) {
    // 直接走内核扩展调用（KSU_EXTENSION_DYNAMIC_MANAGER），不依赖设备上的 ksud 版本。
    struct ksu_manager_cmd cmd = {};
    cmd.operation = static_cast<uint32_t>(op);
    cmd.enabled = enabled ? 1 : 0;
    cmd.cert_size = static_cast<uint32_t>(certSize);
    cmd.uid = static_cast<uint32_t>(uid);
    // 超长参数直接判 EINVAL，绝不截断：strncpy 会把 65 位以上的 hash 截成 64 位，
    // 而截断结果恰好满足内核 hash_valid() 的「64 个十六进制字符」判定，等于把错参数洗成合法参数。
    bool argTooLong = false;
    if (pkg != nullptr) {
        const char *s = env->GetStringUTFChars(pkg, nullptr);
        if (s != nullptr) {
            const size_t len = strlen(s);
            if (len >= sizeof(cmd.package)) {
                argTooLong = true;
            } else {
                memcpy(cmd.package, s, len);
                cmd.package[len] = '\0';
            }
            env->ReleaseStringUTFChars(pkg, s);
        }
    }
    if (hash != nullptr) {
        const char *s = env->GetStringUTFChars(hash, nullptr);
        if (s != nullptr) {
            const size_t len = strlen(s);
            if (len >= sizeof(cmd.hash)) {
                argTooLong = true;
            } else {
                memcpy(cmd.hash, s, len);
                cmd.hash[len] = '\0';
            }
            env->ReleaseStringUTFChars(hash, s);
        }
    }
    // -22 = -EINVAL，与内核参数校验失败的返回码一致，上层按「参数错误」处理
    int rc = argTooLong
                 ? -22
                 : ((op == KSU_MANAGER_GET) ? dynamic_manager_get(&cmd) : dynamic_manager_set(&cmd));
    std::string out = "rc:" + std::to_string(rc) + "\n";
    if (rc == 0 && op == KSU_MANAGER_GET) {
        out += "enabled:" + std::string(cmd.enabled ? "1" : "0") + "\n";
        uint32_t n = cmd.count > KSU_MANAGER_MAX_ENTRIES ? KSU_MANAGER_MAX_ENTRIES : cmd.count;
        for (uint32_t i = 0; i < n; i++) {
            out += std::string(cmd.entries[i].package) + "\t" +
                   std::to_string(cmd.entries[i].cert_size) + "\t" +
                   std::string(cmd.entries[i].hash) + "\t" +
                   std::to_string(cmd.entries[i].uid) + "\n";
        }
    }
    return env->NewStringUTF(out.c_str());
}


int fork_dont_care_and_exec_ksud(const char *path, const char *pkg) {
    int pid = fork();
    if (pid < 0) {
        PLOGE("fork");
        return pid;
    } else if (pid > 0) {
        int status = 0;
        if (TEMP_FAILURE_RETRY(waitpid(pid, &status, 0)) < 0) {
            PLOGE("waitpid");
            return -1;
        }
        if (!WIFEXITED(status) || WEXITSTATUS(status) != 0) {
            LOGE("magica bootstrap child failed, status=%d", status);
        }
        return pid;
    }

    if (setuid(0) != 0) {
        PLOGE("setuid");
        _exit(1);
    }

    pid = fork();
    if (pid < 0) {
        PLOGE("fork 2");
        _exit(1);
    } else if (pid > 0) {
        _exit(0);
    }

    execl(path, "ksud", "late-load", "--magica", "5555", "--package-name", pkg, nullptr);
    PLOGE("exec magica");
    _exit(1);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_sukisu_ultra_magica_AppZygotePreload_forkDontCareAndExecKsud(JNIEnv *env, jclass clazz,
                                                                        jstring ksud_path, jstring pkg_name) {
    auto path = env->GetStringUTFChars(ksud_path, nullptr);
    auto pkg = env->GetStringUTFChars(pkg_name, nullptr);
    if (path == nullptr || pkg == nullptr) {
        if (path != nullptr) env->ReleaseStringUTFChars(ksud_path, path);
        if (pkg != nullptr) env->ReleaseStringUTFChars(pkg_name, pkg);
        return;
    }
    LOGD("executing magica %s (pkg %s)", path, pkg);
    fork_dont_care_and_exec_ksud(path, pkg);
    env->ReleaseStringUTFChars(ksud_path, path);
    env->ReleaseStringUTFChars(pkg_name, pkg);
}

// Custom
extern "C"
JNIEXPORT jstring JNICALL
Java_com_sukisu_ultra_Natives_getFullVersion(JNIEnv *env, jobject) {
    char buff[255] = {};
    if (get_full_version(buff)) {
        return env->NewStringUTF(buff);
    }
    return nullptr;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_sukisu_ultra_Natives_getHookType(JNIEnv *env, jobject) {
    char hook_type[32] = {};
    if (get_hook_type(hook_type)) {
        return env->NewStringUTF(hook_type);
    }
    return nullptr;
}
