//----GPL-3.0, as JJParser, which it is linked with.
#define _POSIX_C_SOURCE 200809L
#include <stdio.h>
#include <stdlib.h>
#include "DataTypes.h"
#include "Utilities.h"
#include "FileUtilities.h"
#include "Tokenizer.h"
#include "Signature.h"
#include "Parsing.h"
#include "PrintTSTP.h"
#include "List.h"
#include "TPTPFormat.h"
//----Defined in PrintTSTP.c, not declared in PrintTSTP.h
void PrintFileListOfAnnotatedTSTPNodes(PRINTFILE Stream,SIGNATURE Signature,LISTNODE Head,
PrintFormatType Format,int Pretty);
//-------------------------------------------------------------------------------------------------
char * TPTPFormat(const char * Input) {

    SIGNATURE Signature;
    LISTNODE Head;
    READFILE Stream;
    PRINTFILE Output;
    FILE * Memory;
    char * Result = NULL;
    size_t Length = 0;

//----Comments and blank lines between records are records too
    SetNeedForNonLogicTokens(1);
    Signature = NewSignature();
    Stream = OpenStringReadFile((char *)Input);
//----Includes are not expanded, so no file is opened
    Head = ParseREADFILEOfFormulae(Stream,Signature,0,NULL);
    CloseReadFile(Stream);
//----A FILE in memory that grows as needed (JJParser's string print files are fixed size); with no
//----file name ClosePrintFile leaves it open, so it is closed here
    Memory = open_memstream(&Result,&Length);
    Output = OpenFILEPrintFile(Memory,NULL);
    PrintFileListOfAnnotatedTSTPNodes(Output,Signature,Head,tptp,1);
    ClosePrintFile(Output);
    fclose(Memory);
    FreeListOfAnnotatedFormulae(&Head,Signature);
    FreeSignature(&Signature);
    return(Result);
}
//-------------------------------------------------------------------------------------------------
void TPTPFormatFree(char * Text) {

    free(Text);
}
//-------------------------------------------------------------------------------------------------
