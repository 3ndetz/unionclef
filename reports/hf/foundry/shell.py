from pathlib import Path
src=Path('../multiverse/robot.py').read_text(encoding='utf-8-sig')
exec(src[:src.index('# Continuous studio cove')])
