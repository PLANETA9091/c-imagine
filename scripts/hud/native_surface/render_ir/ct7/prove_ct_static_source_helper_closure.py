#!/usr/bin/env python3
"""Verify original helper source bytecode used by deterministic shift callback
closure. Source registration object identities are current snapshot facts."""
import argparse,pathlib,subprocess,re,hashlib,zipfile,json
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--create',required=True,type=pathlib.Path);p.add_argument('--ponder',required=True,type=pathlib.Path);p.add_argument('--registrate',required=True,type=pathlib.Path);p.add_argument('--out',required=True,type=pathlib.Path);a=p.parse_args()
spec=[
 (a.ponder,'net.createmod.catnip.data.Couple','T get(boolean);',['getFirst:','getSecond:']),
 (a.ponder,'net.createmod.catnip.data.Pair','F getFirst();',['Field first:']),
 (a.ponder,'net.createmod.catnip.data.Pair','S getSecond();',['Field second:']),
 (a.registrate,'com.tterrag.registrate.util.entry.BlockEntry','boolean has(net.minecraft.world.level.block.state.BlockState);',['BlockState.getBlock:','Method is:']),
 (a.registrate,'com.tterrag.registrate.util.entry.RegistryEntry','boolean is(X);',['Method get:','if_acmpne']),
 (a.create,'com.simibubi.create.content.contraptions.chassis.LinearChassisBlock','BooleanProperty getGlueableSide(net.minecraft.world.level.block.state.BlockState, net.minecraft.core.Direction);',['Direction.getAxis:','BlockState.getValue:','Direction.getAxisDirection:','Field STICKY_TOP:','Field STICKY_BOTTOM:']),
 (a.create,'com.simibubi.create.content.logistics.vault.ItemVaultBlock','Axis getVaultBlockAxis(net.minecraft.world.level.block.state.BlockState);',['Method isVault:','Field HORIZONTAL_AXIS:','BlockState.getValue:']),
 (a.create,'com.simibubi.create.content.logistics.vault.ItemVaultBlock','boolean isLarge(net.minecraft.world.level.block.state.BlockState);',['Method isVault:','Field LARGE:','BlockState.getValue:','Boolean.booleanValue:']),
 (a.create,'com.simibubi.create.content.logistics.vault.ItemVaultBlock','boolean isVault(net.minecraft.world.level.block.state.BlockState);',['Field com/simibubi/create/AllBlocks.ITEM_VAULT:','BlockEntry.has:'])]
rows=[]
for jar,cls,sig,need in spec:
 text=subprocess.check_output(['javap','-p','-c','-classpath',str(jar),cls],text=True);match=re.search(re.escape(sig)+r'\s*\n(.*?)(?=\n  \S|\Z)',text,re.S);assert match,(cls,sig);body=match.group(1);assert all(x in body for x in need),(cls,sig);assert not re.search(r'\b(putfield|putstatic|invokeinterface.*(?:Random|World)|invokedynamic|monitorenter)\b',body)
 with zipfile.ZipFile(jar)as z:b=z.read(cls.replace('.','/')+'.class')
 rows.append({'sourceOriginalClass':cls,'sourceOriginalMethod':sig,'sourceClassSHA256':hashlib.sha256(b).hexdigest(),'sourceNativeRawResourceHelperProved':True})
a.out.write_text(json.dumps({'sourceOriginalMethods':rows,'sourceOriginalStaticRecipeCaptureStillRequired':True},indent=2));print('original source helpers',len(rows))
