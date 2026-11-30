# Builds upstream JJParser (jjparser/, unchanged) and our entry point TPTPFormat (TPTPFormat.h) as one
# shared library.
# sbt runs this from core's resource generator with OUT set; no libcurl (JJPARSER_DISABLE_CURL).
CC ?= cc
OUT ?= build/libtptpformat.so
JJ := jjparser
# upstream's object list (jjparser/Makefile)
NAMES := ListStatistics List Examine Modify Tree TreeStatistics ParseTPTP ParseTSTP PrintTSTP Parsing \
	Signature Tokenizer Utilities Compare Interpret PrintXML PrintSMT2 PrintDFG PrintOtter PrintKIF PrintSUMO \
	PrintLP PrintDK FileUtilities SystemOnTPTP Statistics
SRCS := $(NAMES:%=$(JJ)/%.c) TPTPFormat.c
CFLAGS := -O2 -fPIC -w -DJJPARSER_DISABLE_CURL -I$(JJ)

$(OUT): $(SRCS) $(wildcard $(JJ)/*.h) TPTPFormat.h Makefile
	mkdir -p $(dir $(OUT))
	$(CC) $(CFLAGS) -shared -o $(OUT) $(SRCS) -lm

.PHONY: clean
clean:
	rm -rf build
