#!/usr/bin/env python3
"""Restore the AngelScript 2.31 name-resolution rule that OpenSpades' scripts rely on.

In AngelScript >= 2.33 a bare call `Cursor(...)` inside a class that has a member
property/accessor called `Cursor` is resolved to that member (and then needs opCall),
so the constructor of the class `Cursor` is never found. OpenSpades' UIElement has
`Cursor@ Cursor` and scripts call `Cursor(...)` as a constructor. In 2.31 a member was
only considered callable if it was a function pointer.

Patch: in asCCompiler::CompileFunctionCall, when the name resolves to a class property or
property accessor that is neither a funcdef nor has opCall, and a type of that name exists,
compile it as a construct call instead.

usage: angelscript-type-over-property.py <path to as_compiler.cpp>
"""
import sys

p = sys.argv[1]
s = open(p, encoding="latin-1", newline="").read()
nl = "\r\n" if "\r\n" in s else "\n"
s = s.replace("\r\n", "\n")

anchor = (
    "\t\t// Variables/properties can be used as functions if they have the opCall\n"
    "\t\n"
)
if s.count(anchor) != 1:
    # tolerate trailing whitespace differences
    anchor = "\t\t// Variables/properties can be used as functions if they have the opCall\n"
assert s.count(anchor) == 1, "anchor not found exactly once"

patch = anchor + """
		// OpenSpades patch: restore AngelScript 2.31 behaviour. A class member property that is
		// neither a funcdef nor has opCall must not hide a type of the same name.
		if( !objectType && (symbolType == SL_CLASSPROPACCESS || symbolType == SL_CLASSPROP) )
		{
			asCObjectType *osOwner = CastToObjectType(lookupResult.type.dataType.GetTypeInfo());
			asCDataType osPropType;
			bool osHavePropType = false;
			if( osOwner )
			{
				if( symbolType == SL_CLASSPROP )
				{
					asCDataType osOwnerDt = asCDataType::CreateType(osOwner, false);
					asCObjectProperty *osProp = builder->GetObjectProperty(osOwnerDt, name.AddressOf());
					if( osProp )
					{
						osPropType = osProp->type;
						osHavePropType = true;
					}
				}
				else
				{
					asCString osGetName = "get_" + name;
					for( asUINT osM = 0; osM < osOwner->methods.GetLength(); osM++ )
					{
						asCScriptFunction *osF = engine->scriptFunctions[osOwner->methods[osM]];
						if( osF->name == osGetName && osF->parameterTypes.GetLength() == 0 )
						{
							osPropType = osF->returnType;
							osHavePropType = true;
							break;
						}
					}
				}
			}
			if( osHavePropType && !osPropType.IsFuncdef() )
			{
				asCArray<int> osOpCalls;
				if( osPropType.IsObject() )
					builder->GetObjectMethodDescriptions("opCall", CastToObjectType(osPropType.GetTypeInfo()), osOpCalls, false);
				if( osOpCalls.GetLength() == 0 )
				{
					bool osIsValidType = false;
					builder->CreateDataTypeFromNode(node->firstChild, script, outFunc->nameSpace, false, outFunc->objectType, false, &osIsValidType, 0, &m_namespaceVisibility);
					if( osIsValidType )
						return CompileConstructCall(node, ctx);
				}
			}
		}

"""
s = s.replace(anchor, patch)
if nl == "\r\n":
    s = s.replace("\n", "\r\n")
open(p, "w", encoding="latin-1", newline="").write(s)
print("patched", p)
