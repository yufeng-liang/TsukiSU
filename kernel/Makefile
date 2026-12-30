KDIR := $(KDIR)
MDIR := $(realpath $(dir $(abspath $(lastword $(MAKEFILE_LIST)))))
ODIR := $(MDIR)
KMI := $(notdir $(patsubst %/,%,$(KDIR)))

# Linux 6.13 added MO= for a separate module output directory. Prefer the
# release recorded by the prepared kernel tree; if it is missing or cannot be
# parsed, preserve the historical KMI-based selection as the fallback.
KERNEL_RELEASE_FILE := $(KDIR)/include/config/kernel.release
KERNEL_RELEASE := $(shell cat $(KERNEL_RELEASE_FILE) 2>/dev/null)
KERNEL_HAS_MO := $(shell awk -F. 'NR == 1 { gsub(/\r/, "", $$2); if ($$1 ~ /^[0-9]+$$/ && $$2 ~ /^[0-9]+$$/) { if ($$1 > 6 || ($$1 == 6 && $$2 >= 13)) print "1"; else print "0" } else { print "unknown" }; exit }' "$(KERNEL_RELEASE_FILE)" 2>/dev/null)

ifeq ($(filter 0 1,$(KERNEL_HAS_MO)),)
ifeq ($(KMI),android17-6.18)
KERNEL_HAS_MO := 1
else
KERNEL_HAS_MO := 0
endif
endif

ifeq ($(KERNEL_HAS_MO),1)
KBUILD_ARGS := M=$(MDIR) MO=$(ODIR)
else
KBUILD_ARGS := M=$(ODIR) src=$(MDIR)
endif

$(info -- KDIR: $(KDIR))
$(info -- MDIR: $(MDIR))
$(info -- OUTPUT DIR: $(ODIR))
$(info -- KMI: $(KMI))
$(info -- KERNEL RELEASE: $(KERNEL_RELEASE))
$(info -- KERNEL HAS MO: $(KERNEL_HAS_MO))
$(info -- KBUILD_ARGS: $(KBUILD_ARGS))

.PHONY: all compdb clean format check-format

all: check_symbol
	$(MAKE) -C $(KDIR) $(KBUILD_ARGS) modules compile_commands.json -j$(shell nproc)
	./check_symbol $(ODIR)/kernelsu.ko $(KDIR)/vmlinux

compdb:
	python3 $(MDIR)/.vscode/generate_compdb.py -O $(ODIR) $(MDIR)
clean:
	$(MAKE) -C $(KDIR) $(KBUILD_ARGS) clean
	rm check_symbol
check_symbol: tools/check_symbol.c
	$(CC) tools/check_symbol.c -o check_symbol
# preinit/runner/nolibc is vendored verbatim, keep it out of formatting
FORMAT_FILES = find . -path ./preinit/runner/nolibc -prune -o \( -name "*.c" -o -name "*.h" \) -print0

format:
	$(FORMAT_FILES) | xargs -0 clang-format -i
check-format:
	$(FORMAT_FILES) | xargs -0 clang-format --dry-run --Werror

# Keep a new line here!! Because someone may append config
