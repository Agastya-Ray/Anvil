// Everything except HTML and JavaScript runs inside the box's own Linux machine.
export const LANGS = {
  python: {name: 'Python', file: 'main.py', run: 'python3 main.py', start: 'name = input("Your name? ")\nprint(f"Hello {name}, from inside the box")\n'},
  javascript: {name: 'JavaScript', file: 'main.js', start: 'const nums = [1, 2, 3];\nconsole.log(nums.map(n => n * n));\n'},
  html: {name: 'Web page', file: 'index.html', start: '<!doctype html>\n<meta name="viewport" content="width=device-width">\n<style>\n  body { font: 24px sans-serif; display: grid; place-items: center; height: 90vh }\n</style>\n<button onclick="this.textContent = ++n">Tap me</button>\n<script>let n = 0</script>\n'},
  shell: {name: 'Shell script', file: 'main.sh', run: 'bash main.sh', start: 'echo "Running on $(uname -sm)"\ndf -h /\n'},
  c: {name: 'C', file: 'main.c', need: 'gcc', pkg: 'gcc musl-dev', run: 'gcc -o /tmp/a main.c -lm && /tmp/a', start: '#include <stdio.h>\n\nint main(void) {\n  puts("Hello from C");\n}\n'},
  cpp: {name: 'C++', file: 'main.cpp', need: 'g++', pkg: 'g++', run: 'g++ -o /tmp/a main.cpp && /tmp/a', start: '#include <iostream>\n\nint main() {\n  std::cout << "Hello from C++\\n";\n}\n'},
  node: {name: 'Node.js', file: 'main.mjs', need: 'node', pkg: 'nodejs npm', run: 'node main.mjs', start: 'import os from "node:os";\nconsole.log(os.platform(), process.version);\n'},
  lua: {name: 'Lua', file: 'main.lua', need: 'lua5.4', pkg: 'lua5.4', run: 'lua5.4 main.lua', start: 'print("Hello from Lua")\n'},
  ruby: {name: 'Ruby', file: 'main.rb', need: 'ruby', pkg: 'ruby', run: 'ruby main.rb', start: 'puts "Hello from Ruby"\n'},
  php: {name: 'PHP', file: 'main.php', need: 'php84', pkg: 'php84', run: 'php84 main.php', start: '<?php\necho "Hello from PHP\\n";\n'},
  perl: {name: 'Perl', file: 'main.pl', need: 'perl', pkg: 'perl', run: 'perl main.pl', start: 'print "Hello from Perl\\n";\n'}
};
