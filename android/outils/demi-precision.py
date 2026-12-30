"""Divise par deux la taille d'un modèle ONNX : poids stockés en 16 bits, reconvertis en 32 bits au chargement."""
import sys
import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper

modele = onnx.load(sys.argv[1])
g = modele.graph
conversions = []
for k, poids in enumerate(list(g.initializer)):
    if poids.data_type != TensorProto.FLOAT:
        continue
    a = numpy_helper.to_array(poids)
    if a.size < 512 or np.abs(a).max() > 6e4:
        continue
    nom = poids.name
    g.initializer.remove(poids)
    g.initializer.append(numpy_helper.from_array(a.astype(np.float16), nom + "_h"))
    conversions.append(helper.make_node("Cast", [nom + "_h"], [nom], to=TensorProto.FLOAT, name=f"demi_{k}"))
noeuds = conversions + list(g.node)
del g.node[:]
g.node.extend(noeuds)
onnx.save(modele, sys.argv[2])
