#ifndef TPTPFORMAT_H
#define TPTPFORMAT_H
//----Our entry point into upstream JJParser: TPTP text in, TPTP4X's human layout out, in memory only.
//----The input must be valid TPTP: on an error JJParser prints it and exits. Free the result with
//----TPTPFormatFree. Not reentrant: JJParser keeps global state, so callers serialize calls.
char * TPTPFormat(const char * Input);
void TPTPFormatFree(char * Text);
#endif
