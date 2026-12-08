"""Static regression checks for the 0.2 manufactured-material progression."""
import json
from collections import Counter
from pathlib import Path
R = Path(__file__).resolve().parents[2]
P = [R / 'platform' / v / 'src/main/resources/data/mainframe/recipe' for v in ('1.21.1','26.1.2')]
F = R / 'common/src/main/resources/data/mainframe/fabrication'
def load(p): return json.loads(p.read_text(encoding='utf-8'))
def normalize(d):
    d = json.loads(json.dumps(d))
    if 'key' in d:
        d['key'] = {k: v.get('item', v) if isinstance(v, dict) else v for k, v in d['key'].items()}
    if 'ingredients' in d:
        d['ingredients'] = [x.get('item',x) if isinstance(x,dict) else x for x in d['ingredients']]
    return d
def counts(d):
    key=d['key']; return Counter((key[c].get('item') if isinstance(key[c],dict) else key[c]) for row in d['pattern'] for c in row if c != ' ')
assert {x.name for x in P[0].glob('*.json')} == {x.name for x in P[1].glob('*.json')}
for a in P[0].glob('*.json'):
    assert normalize(load(a)) == normalize(load(P[1]/a.name)), a.name
    d=load(a)
    if 'pattern' in d:
        assert set(''.join(d['pattern'])) - {' '} == set(d['key']), a.name
for n, source in [('conductive_plate','silverspar'),('optical_lens','cinderglass')]:
    d=load(F/'press'/f'{n}.json')
    expected = {'conductive_plate': [('mainframe:silverspar', 1), ('minecraft:copper_ingot', 2)], 'optical_lens': [('mainframe:cinderglass', 1), ('minecraft:glass_pane', 4)]}
    assert d['machine']=='industrial_press' and [(i['item'],i['count']) for i in d['ingredients']]==expected[n] and d['result']=={'item':'mainframe:'+n,'count':1} and d['work']==400
    assert (R/'common/src/main/resources/assets/mainframe/textures/item'/f'{n}.png').is_file()
    assert (R/'platform/26.1.2/src/main/resources/assets/mainframe/items'/f'{n}.json').is_file()
thermal=load(P[0]/'thermal_conductor.json')
assert thermal['pattern']==['IPI','PCP','IPI'] and counts(thermal)==Counter({'minecraft:iron_ingot':4,'mainframe:conductive_plate':4,'minecraft:copper_block':1}) and thermal['result']['count']==1
gen=load(P[0]/'thermoelectric_generator.json')
assert counts(gen)==Counter({'minecraft:iron_ingot':4,'minecraft:copper_ingot':3,'minecraft:redstone':1,'mainframe:silverspar':1})
assert gen['result']['count']==1
for n in ('basic_computer','industrial_press','power_cable','network_cable','patch_lead','circuit_board','circuit_trace','cooling_fin','power_distributor'):
    d=load(P[0]/f'{n}.json')
    assert not ({'mainframe:conductive_plate','mainframe:optical_lens','mainframe:cinderglass'} & set(counts(d))), n
assert counts(load(P[0]/'laser_fabricator.json'))['mainframe:optical_lens']==1
assert counts(load(P[0]/'fibre_cable.json'))['mainframe:optical_lens']==2
for n in ('battery_cell','drive_platter'):
    d=load(F/'press'/f'{n}.json'); assert len(d['ingredients'])<=3 and any(i['item']=='mainframe:conductive_plate' for i in d['ingredients'])
assert any(i['item']=='mainframe:silverspar' for i in load(F/'press/logic_wafer.json')['ingredients'])
for f in F.rglob('*.json'):
    d=load(f); assert len(d['ingredients'])<=3 and d['work']>0 and d['result']['count']>0, f
print(f'Checked {len(list(P[0].glob("*.json")))} cross-platform crafting recipes, starter inputs, exact thermal recipes and {len(list(F.rglob("*.json")))} fabrication recipes.')
