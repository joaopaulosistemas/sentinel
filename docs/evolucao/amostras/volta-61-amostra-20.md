# Amostra de 20 achados - volta 61 (fatihtuzunn/vulnerable_react_app)

Classifique cada um: VERDADEIRO (falha real), FALSO POSITIVO ou DUVIDA.

1. [MEDIUM] `sentinel-node-credencial-literal-atribuida` em `src/components/Search.jsx:4`
   trecho: `const API_KEY = 'API_KEY_LEAK_12345'; // Hardcoded API key`
   classificacao: ____

2. [MEDIUM] `sentinel-react-dangerously` em `src/pages/XssAll.jsx:132`
   trecho: `<div dangerouslySetInnerHTML={{ __html: storageContent }} />`
   classificacao: ____

3. [MEDIUM] `sentinel-node-credencial-literal-atribuida` em `src/config.js:5`
   trecho: `PASSWORD: 'SuperSecretDBPassword!',`
   classificacao: ____

4. [MEDIUM] `sentinel-int-axios-sem-timeout` em `src/pages/nosql/Login.jsx:13`
   trecho: `const response = await axios.post("http://localhost:5000/login", {`
   classificacao: ____

5. [MEDIUM] `sentinel-ts-token-em-localstorage` em `src/pages/JwtTampering.jsx:8`
   trecho: `localStorage.setItem('jwtToken', fakeToken);`
   classificacao: ____

6. [MEDIUM] `sentinel-ts-token-em-localstorage` em `src/components/Auth.jsx:15`
   trecho: `localStorage.setItem('authToken', Config.JWT_SECRET); // Storing JWT insecurely`
   classificacao: ____

7. [MEDIUM] `sentinel-xss-inner-html` em `src/pages/Xss.jsx:77`
   trecho: `document.getElementById('dynamic').innerHTML = output`
   classificacao: ____

8. [HIGH] `sentinel-api-jwt-chave-fixa-js` em `backend/server.js:64`
   trecho: `const token = jwt.sign({ id: user._id }, SECRET_KEY, { expiresIn: "1h" });`
   classificacao: ____

9. [LOW] `sentinel-ts-console-log` em `backend/server.js:94`
   trecho: `app.listen(PORT, () => console.log(`Sunucu ${PORT} portunda çalışıyor`));`
   classificacao: ____

10. [MEDIUM] `sentinel-ts-token-em-localstorage` em `src/pages/Login.jsx:13`
   trecho: `localStorage.setItem('authToken', Config.JWT_SECRET); // Insecure storage`
   classificacao: ____

11. [MEDIUM] `sentinel-xss-inner-html` em `src/pages/XssAll.jsx:90`
   trecho: `document.getElementById('injectedButton').innerHTML = attributeValue;`
   classificacao: ____

12. [MEDIUM] `sentinel-react-dangerously` em `src/components/XssTest.jsx:25`
   trecho: `<p dangerouslySetInnerHTML={{ __html: userInput }} />`
   classificacao: ____

13. [MEDIUM] `sentinel-xss-inner-html` em `src/pages/XssAll.jsx:27`
   trecho: `commentNode.innerHTML = `<p>${comment}</p>`; // Vulnerable to DOM Injection`
   classificacao: ____

14. [MEDIUM] `sentinel-int-axios-sem-timeout` em `src/pages/nosql/Register.jsx:11`
   trecho: `await axios.post("http://localhost:5000/register", {`
   classificacao: ____

15. [LOW] `sentinel-fe-100vh` em `src/App.css:18`
   trecho: `min-height: 100vh;`
   classificacao: ____

16. [MEDIUM] `sentinel-node-credencial-literal-atribuida` em `src/config.js:6`
   trecho: `JWT_SECRET: 'VERY_INSECURE_JWT_SECRET',`
   classificacao: ____

17. [MEDIUM] `sentinel-ts-token-em-localstorage` em `src/pages/nosql/Login.jsx:17`
   trecho: `localStorage.setItem("token", response.data.token);`
   classificacao: ____

18. [MEDIUM] `sentinel-node-nosql-operador` em `backend/server.js:58`
   trecho: `const user = await User.findOne({ username, password });`
   classificacao: ____

19. [MEDIUM] `sentinel-int-fetch-sem-timeout` em `src/components/Search.jsx:9`
   trecho: `const res = await fetch(`http://example-api.com/data?apiKey=${API_KEY}`);`
   classificacao: ____

20. [HIGH] `sentinel-api-jwt-chave-fixa-js` em `backend/server.js:76`
   trecho: `jwt.verify(token, SECRET_KEY, async (err, decoded) => {`
   classificacao: ____
